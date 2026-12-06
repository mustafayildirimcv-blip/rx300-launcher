#!/usr/bin/env python3
"""RX300 Android 10 araçta uçtan uca kabul testi. Python standart kütüphanesi yeterli."""
import argparse
from datetime import datetime
import json
from pathlib import Path
import re
import shutil
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PACKAGE = "tr.rx300.launcher"
MAIN = PACKAGE + "/.MainActivity"
REPORT = "/sdcard/Android/data/" + PACKAGE + "/files/perf_rapor.txt"


class Device:
    def __init__(self, adb, serial, directory):
        self.adb = [str(adb), "-s", serial]
        self.directory = directory

    def run(self, *args, timeout=30, binary=False):
        completed = subprocess.run(self.adb + list(args), capture_output=True, timeout=timeout)
        if completed.returncode:
            raise RuntimeError(completed.stderr.decode("utf-8", "replace").strip()
                               or completed.stdout.decode("utf-8", "replace").strip())
        return completed.stdout if binary else completed.stdout.decode("utf-8", "replace")

    def tree(self):
        name = "/sdcard/rx300-unit-test-ui.xml"
        self.run("shell", "uiautomator", "dump", name, timeout=12)
        return ET.fromstring(self.run("exec-out", "cat", name, timeout=8))

    def wait(self, label, timeout=15):
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            try:
                root = self.tree()
                for node in root.iter("node"):
                    if label in (node.get("text"), node.get("content-desc")):
                        return node
            except (RuntimeError, ET.ParseError, subprocess.TimeoutExpired):
                time.sleep(0.5)
        raise AssertionError(f"Ekranda görünmedi: {label}")

    def tap(self, label, timeout=15):
        node = self.wait(label, timeout)
        bounds = re.findall(r"-?\d+", node.get("bounds", ""))
        if len(bounds) != 4:
            raise AssertionError(f"Dokunma alanı yok: {label}")
        x1, y1, x2, y2 = map(int, bounds)
        if x1 >= x2 or y1 >= y2:
            raise AssertionError(f"Dokunma alanı boş: {label}")
        self.run("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))

    def activity(self, name, timeout=12):
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            s = self.run("shell", "dumpsys", "activity", "activities")
            for line in s.splitlines():
                if "ResumedActivity" in line and (PACKAGE + "/" + name in line
                        or PACKAGE + "/" + PACKAGE + name in line):
                    return
            time.sleep(0.5)
        raise AssertionError(f"Açılan ekran doğrulanamadı: {name}")

    def screenshot(self, name):
        png = self.run("exec-out", "screencap", "-p", binary=True)
        if not png.startswith(b"\x89PNG\r\n\x1a\n"):
            raise RuntimeError("Ekran görüntüsü alınamadı")
        (self.directory / (name + ".png")).write_bytes(png)

    def home(self):
        output = self.run("shell", "am", "start", "-W", "-n", MAIN, timeout=35)
        if "Error" in output:
            raise RuntimeError(output.strip())
        self.activity(".MainActivity")

    def back(self):
        self.run("shell", "input", "keyevent", "4")

    def apps(self, label, activity):
        self.home()
        try:
            self.tap("Paneli göster", timeout=2)
        except AssertionError:
            pass
        self.tap("Uygulamalar")
        self.activity(".AppsActivity")
        self.tap(label)
        self.activity(activity)

    def write(self, name, content):
        (self.directory / name).write_text(content, encoding="utf-8")


class Skip(Exception):
    pass


def navigation(device, destination):
    device.home()
    root = device.tree()
    descriptions = [node.get("content-desc", "") for node in root.iter("node")]
    if any("Rota açık" in desc for desc in descriptions):
        raise Skip("Başlamış bir rota var")
    if "GPS bağlı" not in descriptions:
        raise Skip("Rota testi için GPS konumu gerekiyor")
    try:
        if destination:
            device.run("shell", "am", "start", "-n", MAIN, "--es", "nav_ll", destination,
                       "--es", "nav_name", "Test")
        else:
            device.tap("Eve git")
        device.wait("Harita · Rota açık · Sürüş Radarı görünür", timeout=35)
        device.screenshot("rota-ve-surus-radari")
        device.tap("Rotayı durdur")
        device.wait("Harita")
        return "Rota ve görünür Sürüş Radarı doğrulandı, test rotası kapatıldı"
    finally:
        try:
            device.tap("Rotayı durdur", timeout=4)
        except (AssertionError, RuntimeError, subprocess.TimeoutExpired):
            pass


def performance(device, audio, listen):
    device.apps("Performans", ".PerfActivity")
    if audio:
        marker = "12 adımlı ses testi başladı"
        previous = device.run("logcat", "-d", "-s", "RXSES:I", "*:S").splitlines()
        previous = set(previous)
        if listen:
            print("Anonsları dinle ve Bluetooth müziği takip et. Test sonunda gözlemini soracağım.", flush=True)
        device.tap("Ses testi ×12")
        try:
            deadline = time.monotonic() + 180
            answer = None
            while time.monotonic() < deadline:
                lines = device.run("logcat", "-d", "-s", "RXSES:I", "*:S").splitlines()
                recent = [line for line in lines if line not in previous]
                start = next((i for i, line in enumerate(recent) if marker in line), None)
                if start is not None:
                    answer = next((line for line in recent[start:] if "ses testi tamamlandı" in line), None)
                if answer:
                    device.write("ses-testi.txt", "\n".join(recent[start:]) + "\n")
                    break
                time.sleep(3)
            if not answer:
                raise AssertionError("12 adımlı ses testi zamanında tamamlanmadı")
            if not re.search(r"tamamladı 12\s*· hata 0\b", answer):
                raise AssertionError(answer)
        finally:
            try:
                device.tap("Testi durdur", timeout=3)
            except (AssertionError, RuntimeError, subprocess.TimeoutExpired):
                pass
    try:
        old_report = device.run("exec-out", "cat", REPORT)
    except RuntimeError:
        old_report = ""
    device.tap("Raporu kaydet")
    updated = ""
    for _ in range(12):
        time.sleep(0.5)
        try:
            updated = device.run("exec-out", "cat", REPORT)
        except RuntimeError:
            continue
        if updated != old_report and "RX300 Launcher" in updated:
            break
    else:
        raise AssertionError("Yeni Performans raporu alınamadı")
    device.write("performans.txt", updated)
    device.screenshot("performans")
    audible = None
    if audio and listen:
        audible = input("12 anons duyuldu ve BT müzik varsa kesilmedi mi? [e/h/bilinmiyor] ").strip().lower()
    return audible


def choose_adb(path):
    if path:
        return Path(path)
    found = shutil.which("adb")
    if found:
        return Path(found)
    bundled = Path.home() / "Downloads/platform-tools-latest-windows/platform-tools/adb.exe"
    if bundled.is_file():
        return bundled
    raise SystemExit("ADB bulunamadı. --adb ile adb.exe yolunu ver.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--parked", action="store_true", help="Araç park hâlinde, ekranda test yapılabilir")
    parser.add_argument("--adb", help="adb veya adb.exe yolu")
    parser.add_argument("--serial", help="Birden fazla ADB cihazı bağlıysa cihaz seri no")
    parser.add_argument("--apk", type=Path, help="İsteğe bağlı APK'yı testten önce güncelle")
    parser.add_argument("--route", help="Rota hedefi enlem,boylam. Varsayılan ev kısayolu.")
    parser.add_argument("--skip-audio", action="store_true", help="12 adımlı oynatma testini atla")
    parser.add_argument("--listen", action="store_true", help="Hoparlör ve BT için gözlem iste")
    parser.add_argument("--output", type=Path, default=Path("rx300-test-raporlari"))
    args = parser.parse_args()
    if not args.parked:
        parser.error("Araç park hâlindeyken --parked ile çalıştır.")
    if args.route:
        try:
            lat, lon = map(float, args.route.split(","))
            if not (-90 <= lat <= 90 and -180 <= lon <= 180):
                raise ValueError()
        except ValueError:
            parser.error("--route enlem,boylam biçiminde olmalı.")
        args.route = f"{lat:.7f},{lon:.7f}"

    adb = choose_adb(args.adb)
    probe = subprocess.run([str(adb), "devices"], capture_output=True, text=True, timeout=20)
    if probe.returncode:
        raise SystemExit(probe.stderr.strip() or "ADB başlatılamadı")
    connected = [line.split()[0] for line in probe.stdout.splitlines() if line.endswith("\tdevice")]
    if args.serial:
        connected = [serial for serial in connected if serial == args.serial]
    if len(connected) != 1:
        raise SystemExit("Tek yetkilendirilmiş ADB cihazı bağla veya --serial ver.")
    directory = args.output / datetime.now().strftime("%Y%m%d-%H%M%S-%f")
    directory.mkdir(parents=True)
    device = Device(adb, connected[0], directory)
    results = []

    def step(name, work):
        started = time.monotonic()
        try:
            detail, state = work(), "GEÇTİ"
        except Skip as e:
            detail, state = str(e), "ATLANDI"
        except (AssertionError, RuntimeError, subprocess.TimeoutExpired, ET.ParseError) as e:
            detail, state = str(e), "HATA"
        results.append({"test": name, "sonuç": state, "süre_sn": round(time.monotonic() - started, 2),
                        "ayrıntı": detail})
        print(f"{state} {name}" + (f" — {detail}" if detail else ""), flush=True)
        return state

    def installed():
        if args.apk:
            check = device.run("install", "-r", str(args.apk.resolve()), timeout=90)
            if "Success" not in check:
                raise AssertionError(check.strip())
        info = device.run("shell", "dumpsys", "package", PACKAGE)
        version = re.search(r"versionCode=(\d+)", info)
        if not version or int(version[1]) < 157:
            raise AssertionError("Bu test için v157 veya daha yeni bir APK gerekli")
        return "v" + version[1]

    def panels():
        device.home()
        try:
            device.tap("Paneli göster", timeout=2)
        except AssertionError:
            pass
        device.tap("Tam ekran")
        try:
            root = device.tree()
            if any(node.get("content-desc") == "Uygulamalar" for node in root.iter("node")):
                time.sleep(0.4)
                if any(node.get("content-desc") == "Uygulamalar" for node in device.tree().iter("node")):
                    raise AssertionError("Sağ panel tam ekranda görünür kaldı")
            device.wait("Paneli göster")
            device.screenshot("harita-tam-ekran")
        finally:
            device.tap("Paneli göster")
        device.wait("Uygulamalar")

    def gps():
        device.home()
        for node in device.tree().iter("node"):
            status = node.get("content-desc")
            if status in ("GPS bağlı", "GPS bağlantısı yok"):
                device.screenshot("ana-ekran")
                if status != "GPS bağlı":
                    raise Skip(status + " · simge doğrulandı")
                return status
        raise AssertionError("GPS simgesi yok")

    def screen(tile, activity, name):
        device.home()
        device.tap(tile)
        device.activity(activity)
        device.screenshot(name)
        device.back()
        device.activity(".MainActivity")

    try:
        old_crashes = set(device.run("logcat", "-d", "-b", "crash", "-v", "threadtime").splitlines())
    except (RuntimeError, subprocess.TimeoutExpired):
        old_crashes = None
    try:
        if step("APK ve sürüm", installed) == "GEÇTİ":
            step("Harita tam ekran ve panel", panels)
            step("GPS simgesi ve fix", gps)
            step("GPS ayrıntıları", lambda: device.apps("GPS durumu", ".GpsActivity"))
            step("Adres arama ekranı", lambda: screen("Nereye?", ".NereyeActivity", "adres-arama"))
            step("Park ekranı", lambda: screen("Park", ".ParkActivity", "park"))
            step("Benzin ekranı", lambda: screen("Benzin", ".FuelActivity", "benzin"))
            step("Rota ve Sürüş Radarı", lambda: navigation(device, args.route))
            audible = []
            def check_performance():
                audible.append(performance(device, not args.skip_audio, args.listen))
            step("Performans raporu ve " + ("ses testi" if not args.skip_audio else "ekran"), check_performance)
            def physical_audio():
                if "h" in audible:
                    raise AssertionError("Anons duyulmadı veya müzik kesildi")
                if "e" not in audible:
                    raise Skip("Hoparlör ve müzik fiziksel dinleme gerektirir")
                return "Sürücü tarafından dinlenerek doğrulandı"
            step("Hoparlör ve Bluetooth gözlemi", physical_audio)
            step("Ana ekrana dönüş", device.home)
    finally:
        try:
            logs = device.run("logcat", "-d", "-b", "crash", "-v", "threadtime").splitlines()
            new = [line for line in logs if old_crashes is None or line not in old_crashes]
            device.write("cokme.txt", "\n".join(new) + "\n")
            device.write("ses-ve-performans-logcat.txt", device.run("logcat", "-d", "-s", "RXSES:I", "RXPERF:I", "*:S"))
            device.write("kare-sureleri.txt", device.run("shell", "dumpsys", "gfxinfo", PACKAGE))
            device.write("bellek.txt", device.run("shell", "dumpsys", "meminfo", PACKAGE))
            if old_crashes is None:
                results.append({"test": "Çökme kaydı", "sonuç": "ATLANDI", "ayrıntı": "Başlangıç kaydı okunamadı"})
            elif any("Process: " + PACKAGE in line for line in new):
                results.append({"test": "Çökme kaydı", "sonuç": "HATA", "ayrıntı": "cokme.txt"})
            else:
                results.append({"test": "Çökme kaydı", "sonuç": "GEÇTİ"})
        except (RuntimeError, subprocess.TimeoutExpired) as e:
            results.append({"test": "Tanı kayıtları", "sonuç": "ATLANDI", "ayrıntı": str(e)})
        if not any(r["sonuç"] == "HATA" for r in results):
            verdict = "EKSİK" if any(r["sonuç"] == "ATLANDI" for r in results) else "GEÇTİ"
        else:
            verdict = "HATA"
        device.write("sonuc.json", json.dumps({"durum": verdict, "testler": results}, ensure_ascii=False, indent=2))
        lines = [f"RX300 araç testi — {verdict}"]
        lines += [f"{r['sonuç']}  {r['test']}" + (f" — {r['ayrıntı']}" if r.get("ayrıntı") else "") for r in results]
        device.write("sonuc.txt", "\n".join(lines) + "\n")
        try:
            device.run("shell", "rm", "-f", "/sdcard/rx300-unit-test-ui.xml", timeout=5)
        except (RuntimeError, subprocess.TimeoutExpired):
            pass
        print(f"Rapor: {directory.resolve()}")
    return {"GEÇTİ": 0, "HATA": 1, "EKSİK": 2}[verdict]


if __name__ == "__main__":
    sys.exit(main())
