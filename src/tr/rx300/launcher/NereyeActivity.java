package tr.rx300.launcher;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** "Nereye?" — çevrimdışı adres araması. Seçilen yere ana ekranda rota başlar. */
public class NereyeActivity extends Activity {

    static final String FILE = "adres_oberbayern_v2.bin";
    // renkler: klasik koyu tema; Ufuk açıksa onCreate'te paletten gelir
    private int BG = 0xFF0A0C10, CARD = 0xFF161B24, LINE = 0xFF2A313D, TXT = 0xFFF2F5FA, DIM = 0xFF8A93A3, ACC = 0xFF8FE9FF;
    private int FAINT = 0xFF5D6675, KEY = 0xFF1A202B, KEY2 = 0xFF28303E, KEYN = 0xFF212D40, KLINE = 0xFF273244, KLINE2 = 0xFF384457,
            KLINEN = 0xFF33445E, NUM = 0xFF93C5FD, PRESS = 0xFF334155, PSTROKE = 0xFF60A5FA, GO = 0xFF2563EB, HOT = 0xFF67E8F9,
            STAR = 0xFFFBBF24, KBG = 0xFF10141C, KBGL = 0xFF263040, SPACE = 0xFF1F2735, SPACEL = 0xFF2F3B4E, ROWDN = 0xFF1C2330, FAVDN = 0xFF243042;

    private static volatile AddressIndex index;

    /** Bu ekran açıkken dizin bırakılmaz. */
    private static volatile int openCount;

    /** Bellek azalınca: dizin bırakılır (ekran açık değilse), sonraki açılışta yeniden okunur. */
    static void dropIndex() {
        if (openCount == 0) index = null;
    }
    private static volatile boolean loading;
    private static String loadError;

    private EditText q;
    private LinearLayout list, favList;
    private TextView status;
    private SharedPreferences prefs;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Handler bg;
    private HandlerThread bgThread;
    private int seq;

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    static File findFile(Context c) {
        ArrayList<File> cand = new ArrayList<>();
        File ext = c.getExternalFilesDir(null);
        if (ext != null) cand.add(new File(ext, FILE));
        cand.add(new File(c.getFilesDir(), FILE));
        cand.add(new File("/sdcard/Download/" + FILE));
        cand.add(new File("/sdcard/" + FILE));
        File any = DataFiles.findCached(c, FILE, FILE);
        if (any != null) cand.add(0, any);
        for (File f : cand) if (f.canRead() && f.length() > 1000) return f;
        return null;
    }

    static NereyeActivity current;

    /** Tanıtım: klavyede tek tek tuşa basar gibi yazar (tuş basılı görünür, sonraki harf ipuçları yanar), sonra ilk sonucu seçer. */
    void demoType(final String text, final long perKeyMs) {
        final android.os.Handler h = new android.os.Handler();
        for (int i = 0; i < text.length(); i++) {
            final String ch = text.substring(i, i + 1).toLowerCase(Locale.ROOT);
            h.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (isFinishing()) return;
                    final TextView k = keyViews.get(ch);
                    if (k != null) {
                        k.setPressed(true);
                        h.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                k.setPressed(false);
                            }
                        }, 160);
                    }
                    insertKey(ch);
                }
            }, i * perKeyMs);
        }
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!isFinishing() && lastHits != null && !lastHits.isEmpty()) pick(lastHits.get(0));
            }
        }, text.length() * perKeyMs + 1800);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        current = this;
        openCount++;
        Ui.apply(this);   // ekran boyutuna göre ölçek (tasarım 1280×720)
        prefs = getSharedPreferences("rx", MODE_PRIVATE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        bgThread = new HandlerThread("adres");
        bgThread.start();
        bg = new Handler(bgThread.getLooper());

        if (Ufuk.enabled(this)) {
            // Ufuk: açık/koyu palet, kutusuz tuşlar (ince çizgi), vurgu paletin rengi
            Ufuk.Pal pl = Ufuk.pal(this);
            BG = pl.dark ? pl.ground : pl.skyBot;
            CARD = Ufuk.mix(BG, pl.txt, 0.04f);
            LINE = pl.line;
            TXT = pl.txt;
            DIM = pl.dim;
            ACC = pl.acc;
            FAINT = pl.faint;
            KEY = KEY2 = KEYN = SPACE = BG;
            KLINE = KLINE2 = KLINEN = SPACEL = KBGL = pl.line;
            NUM = pl.acc;
            PRESS = Ufuk.mix(BG, pl.acc, 0.18f);
            PSTROKE = pl.acc;
            GO = pl.acc;
            HOT = pl.acc;
            STAR = pl.warm;
            KBG = BG;
            ROWDN = FAVDN = Ufuk.mix(BG, pl.acc, 0.12f);
            getWindow().setStatusBarColor(pl.dark ? pl.skyTop : pl.skyTop);
            getWindow().setNavigationBarColor(BG);
        }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(16), dp(12), dp(16), dp(8));

        // --- üst: geri, arama kutusu, temizle
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = button("‹", 44);
        if (Ufuk.enabled(this)) {
            Ufuk.styleBack(back, "");
            back.setText("‹");
            back.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
            back.setGravity(android.view.Gravity.CENTER);
            back.setPadding(0, 0, 0, dp(4));
        }
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        top.addView(back, new LinearLayout.LayoutParams(dp(64), dp(64)));
        q = new EditText(this);
        q.setHint("Nereye?  Adres, sokak ya da yer");
        q.setHintTextColor(FAINT);
        q.setTextColor(TXT);
        q.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        q.setSingleLine(true);
        q.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS);
        q.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        q.setShowSoftInputOnFocus(false);
        q.setPadding(dp(20), 0, dp(20), 0);
        GradientDrawable qb = new GradientDrawable();
        qb.setColor(CARD);
        qb.setCornerRadius(dp(18));
        qb.setStroke(Math.max(1, dp(1)), LINE);
        q.setBackground(qb);
        LinearLayout.LayoutParams qp = new LinearLayout.LayoutParams(0, dp(64), 1f);
        qp.leftMargin = dp(8);
        qp.rightMargin = dp(8);
        top.addView(q, qp);
        TextView clr = button("✕", 28);
        clr.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                q.setText("");
            }
        });
        top.addView(clr, new LinearLayout.LayoutParams(dp(64), dp(64)));
        TextView tg = button("Bot", 16);
        tg.setTextColor(ACC);
        tg.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final EditText ed = new EditText(NereyeActivity.this);
                ed.setHint("Telegram Bot Token (@BotFather)");
                ed.setText(prefs.getString("tg_bot_token", ""));
                ed.setSingleLine(true);
                new android.app.AlertDialog.Builder(NereyeActivity.this)
                        .setTitle("Telegram ile Adres Gönder")
                        .setMessage("1) @BotFather'dan bot token al ve buraya yapıştır.\n2) Botuna /start veya adres/Google Maps linki gönder.")
                        .setView(ed)
                        .setPositiveButton("Kaydet", new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface d, int w) {
                                prefs.edit()
                                        .putString("tg_bot_token", ed.getText().toString().trim())
                                        .remove("tg_chat_id")
                                        .apply();
                            }
                        })
                        .setNegativeButton("İptal", null)
                        .show();
            }
        });
        LinearLayout.LayoutParams tgp = new LinearLayout.LayoutParams(dp(68), dp(64));
        tgp.leftMargin = dp(8);
        top.addView(tg, tgp);
        root.addView(top);

        status = new TextView(this);
        status.setTextColor(DIM);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        status.setPadding(dp(80), dp(8), 0, dp(4));
        root.addView(status);

        LinearLayout split = new LinearLayout(this);
        split.setOrientation(LinearLayout.HORIZONTAL);

        ScrollView svLeft = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        svLeft.addView(list);
        split.addView(svLeft, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));

        View vDiv = new View(this);
        vDiv.setBackgroundColor(LINE);
        LinearLayout.LayoutParams vdp = new LinearLayout.LayoutParams(Math.max(1, dp(1)), LinearLayout.LayoutParams.MATCH_PARENT);
        vdp.leftMargin = dp(8);
        vdp.rightMargin = dp(8);
        split.addView(vDiv, vdp);

        ScrollView svRight = new ScrollView(this);
        favList = new LinearLayout(this);
        favList.setOrientation(LinearLayout.VERTICAL);
        svRight.addView(favList);
        split.addView(svRight, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));

        root.addView(split, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(buildKeyboard());
        setContentView(root);

        q.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) {
            }

            public void onTextChanged(CharSequence s, int a, int b2, int c) {
            }

            public void afterTextChanged(Editable e) {
                query();
            }
        });
        q.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int id, KeyEvent e) {
                if (lastHits != null && !lastHits.isEmpty()) pick(lastHits.get(0));
                return true;
            }
        });
        ensureIndex();
        showHome();
        q.requestFocus();
    }

    private View buildKeyboard() {
        LinearLayout kb = new LinearLayout(this);
        kb.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams kbp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        kbp.topMargin = dp(8);
        kbp.bottomMargin = dp(18);
        kb.setLayoutParams(kbp);
        kb.setPadding(dp(6), dp(8), dp(6), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(KBG);
        bg.setCornerRadius(dp(16));
        bg.setStroke(Math.max(1, dp(1)), KBGL);
        kb.setBackground(bg);

        String[][] rows = {
                {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"},
                {"Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P", "Ü"},
                {"A", "S", "D", "F", "G", "H", "J", "K", "L", "Ö", "Ä"},
                {"Z", "X", "C", "V", "B", "N", "M", "Ş", "Ç", "ß", "⌫"}
        };
        int keyH = dp(48);
        int gap = dp(5);
        keyViews.clear();
        for (int ri = 0; ri < rows.length; ri++) {
            String[] r = rows[ri];
            boolean isNumRow = (ri == 0);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, keyH);
            rlp.bottomMargin = gap;
            for (final String label : r) {
                boolean bk = "⌫".equals(label);
                int bgCol = bk ? KEY2 : (isNumRow ? KEYN : KEY);
                int stCol = bk ? KLINE2 : (isNumRow ? KLINEN : KLINE);
                int txtCol = isNumRow ? NUM : TXT;
                final TextView k = keyBtn(label, bgCol, stCol, txtCol);
                if (!bk) keyViews.put(label.toLowerCase(Locale.ROOT), k);
                k.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
                        if ("⌫".equals(label)) {
                            backspace();
                        } else {
                            insertKey(label.toLowerCase(Locale.ROOT));
                        }
                    }
                });
                LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, bk ? 1.3f : 1f);
                kp.leftMargin = gap / 2;
                kp.rightMargin = gap / 2;
                row.addView(k, kp);
            }
            kb.addView(row, rlp);
        }

        // Alt sıra: Temizle | Geniş Boşluk | Git (alttan yeterince yüksek, rahat tıklanır)
        LinearLayout bot = new LinearLayout(this);
        bot.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(52));

        TextView clear = keyBtn("Temizle", KEY2, KLINE2, TXT);
        clear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
                q.setText("");
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.6f);
        clp.leftMargin = gap / 2; clp.rightMargin = gap / 2;
        bot.addView(clear, clp);

        TextView space = keyBtn("BOŞLUK", SPACE, SPACEL, TXT);
        space.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
                insertKey(" ");
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 5.2f);
        slp.leftMargin = gap / 2; slp.rightMargin = gap / 2;
        bot.addView(space, slp);

        TextView go = keyBtn("Git", GO, PSTROKE, 0xFFFFFFFF);
        go.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
                if (lastHits != null && !lastHits.isEmpty()) pick(lastHits.get(0));
            }
        });
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.8f);
        glp.leftMargin = gap / 2; glp.rightMargin = gap / 2;
        bot.addView(go, glp);

        kb.addView(bot, blp);
        return kb;
    }

    private TextView keyBtn(String text, int color, int strokeColor, int textColor) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(textColor);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, text.length() > 2 ? 16 : 20);
        t.setTypeface(Theme.medium());
        t.setGravity(Gravity.CENTER);
        StateListDrawable st = new StateListDrawable();
        GradientDrawable dn = new GradientDrawable();
        dn.setColor(PRESS);
        dn.setCornerRadius(dp(10));
        dn.setStroke(Math.max(1, dp(1)), PSTROKE);
        GradientDrawable nm = new GradientDrawable();
        nm.setColor(color);
        nm.setCornerRadius(dp(10));
        nm.setStroke(Math.max(1, dp(1)), strokeColor);
        st.addState(new int[]{android.R.attr.state_pressed}, dn);
        st.addState(new int[]{}, nm);
        t.setBackground(st);
        return t;
    }

    private void insertKey(String s) {
        Editable ed = q.getText();
        int st = Math.max(0, q.getSelectionStart());
        int en = Math.max(0, q.getSelectionEnd());
        ed.replace(Math.min(st, en), Math.max(st, en), s);
    }

    private void backspace() {
        Editable ed = q.getText();
        int st = q.getSelectionStart();
        int en = q.getSelectionEnd();
        if (st < 0) st = ed.length();
        if (en < 0) en = ed.length();
        if (st != en) {
            ed.delete(Math.min(st, en), Math.max(st, en));
        } else if (st > 0) {
            ed.delete(st - 1, st);
        }
    }

    @Override
    protected void onDestroy() {
        if (current == this) current = null;
        super.onDestroy();
        bgThread.quitSafely();
        openCount = Math.max(0, openCount - 1);
    }

    private void ensureIndex() {
        if (index != null || loading) return;
        final File f = findFile(this);
        if (f == null) {
            loadError = "Adres dosyası yok: " + FILE + " dosyasını Android/data/" + getPackageName() + "/files/ klasörüne koy";
            status.setText(loadError);
            return;
        }
        loading = true;
        status.setText("Adresler yükleniyor…");
        bg.post(new Runnable() {
            @Override
            public void run() {
                try {
                    index = new AddressIndex(f);
                    loadError = null;
                } catch (Throwable t) {
                    loadError = "Adres dosyası okunamadı: " + t.getMessage();
                }
                loading = false;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing()) return;
                        AddressIndex ix = index;
                        status.setText(loadError != null || ix == null ? String.valueOf(loadError) : String.format(Locale.GERMANY, "%,d adres ve yer hazır", ix.size()));
                        if (q.length() > 0) query();
                    }
                });
            }
        });
    }

    private final java.util.HashMap<String, TextView> keyViews = new java.util.HashMap<>();
    private List<AddressIndex.Hit> lastHits;

    private void resetKeyStyles() {
        for (java.util.Map.Entry<String, TextView> e : keyViews.entrySet()) {
            char ch = e.getKey().charAt(0);
            TextView tv = e.getValue();
            tv.setAlpha(1f);
            tv.setTypeface(Theme.medium());
            tv.setTextColor(Character.isDigit(ch) ? NUM : TXT);
        }
    }

    private void updateKeyHints(String query, List<AddressIndex.Hit> hits) {
        if (keyViews.isEmpty()) return;
        if (query == null || query.trim().length() < 2 || query.endsWith(" ") || hits == null || hits.isEmpty()) {
            resetKeyStyles();
            return;
        }
        String[] parts = query.trim().split("\\s+");
        String last = parts.length > 0 ? AddressIndex.norm(parts[parts.length - 1]) : "";
        if (last.isEmpty()) {
            resetKeyStyles();
            return;
        }
        java.util.HashSet<Character> next = new java.util.HashSet<>();
        for (AddressIndex.Hit h : hits) {
            String nt = AddressIndex.norm(h.title);
            for (String w : nt.split("\\s+")) {
                if (w.startsWith(last) && w.length() > last.length()) {
                    next.add(w.charAt(last.length()));
                }
            }
        }
        if (next.isEmpty()) {
            resetKeyStyles();
            return;
        }
        // Almanca/Türkçe özel karakter eşleşmelerini de parlak tut
        if (next.contains('a')) next.add('ä');
        if (next.contains('o')) next.add('ö');
        if (next.contains('u')) next.add('ü');
        if (next.contains('s')) { next.add('ß'); next.add('ş'); }
        if (next.contains('c')) next.add('ç');

        boolean typingDigits = Character.isDigit(last.charAt(0));
        for (java.util.Map.Entry<String, TextView> e : keyViews.entrySet()) {
            char ch = e.getKey().charAt(0);
            TextView tv = e.getValue();
            boolean isDig = Character.isDigit(ch);
            if (isDig && !typingDigits) {
                tv.setAlpha(0.60f);
                tv.setTypeface(Theme.medium());
                tv.setTextColor(NUM);
            } else if (next.contains(ch)) {
                tv.setAlpha(1f);
                tv.setTypeface(Theme.bold());
                tv.setTextColor(HOT);
            } else {
                tv.setAlpha(0.30f);
                tv.setTypeface(Theme.medium());
                tv.setTextColor(isDig ? NUM : TXT);
            }
        }
    }

    private void query() {
        final String s = q.getText().toString();
        final int my = ++seq;
        if (s.trim().length() < 2) {
            lastHits = null;
            updateKeyHints("", null);
            showHome();
            return;
        }
        final AddressIndex ix = index;
        if (ix == null) {
            ensureIndex();                 // bırakılmışsa yeniden yükle; bitince arama kendiliğinden yapılır
            return;
        }
        final Drive d = Drive.get(this);
        android.location.Location loc = d.loc;
        if (loc == null) {
            try {
                android.location.LocationManager lm = (android.location.LocationManager) getSystemService(LOCATION_SERVICE);
                if (lm != null) {
                    for (String prov : new String[]{android.location.LocationManager.GPS_PROVIDER, android.location.LocationManager.NETWORK_PROVIDER, android.location.LocationManager.PASSIVE_PROVIDER}) {
                        android.location.Location l = lm.getLastKnownLocation(prov);
                        if (l != null && (loc == null || l.getTime() > loc.getTime())) loc = l;
                    }
                }
            } catch (SecurityException ignored) {
            }
        }
        final double la = loc != null ? loc.getLatitude() : Double.NaN, lo = loc != null ? loc.getLongitude() : Double.NaN;
        bg.removeCallbacksAndMessages(null);
        bg.postDelayed(new Runnable() {
            @Override
            public void run() {
                final List<AddressIndex.Hit> r = ix.search(s, la, lo, 12);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (my != seq || isFinishing()) return;
                        lastHits = r;
                        renderHits(r, s.trim().length() >= 3 && r.size() < 4);
                    }
                });
                if (s.trim().length() >= 3 && r.size() < 4) {
                    final List<AddressIndex.Hit> online = OnlineSearch.search(s, la, lo, 8);
                    final ArrayList<AddressIndex.Hit> merged = new ArrayList<>(r);
                    for (AddressIndex.Hit oh : online) {
                        boolean dup = false;
                        for (AddressIndex.Hit lh : r) {
                            if (AddressIndex.dist(lh.lat, lh.lon, oh.lat, oh.lon) < 0.08
                                    && lh.title.equalsIgnoreCase(oh.title)) {
                                dup = true;
                                break;
                            }
                        }
                        if (!dup) merged.add(oh);
                        if (merged.size() >= 14) break;
                    }
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            if (my != seq || isFinishing()) return;
                            lastHits = merged;
                            renderHits(merged, false);
                        }
                    });
                }
            }
        }, 150);
    }

    private void renderHits(List<AddressIndex.Hit> r, boolean searchingOnline) {
        updateKeyHints(q != null ? q.getText().toString() : "", r);
        list.removeAllViews();
        if (r.isEmpty() && !searchingOnline) {
            TextView t = new TextView(NereyeActivity.this);
            t.setText("Sonuç yok. Farklı yazmayı dene (ör. \"7 senef\" veya \"mcdonalds\").");
            t.setTextColor(DIM);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
            t.setPadding(dp(20), dp(24), 0, 0);
            list.addView(t);
        }
        for (AddressIndex.Hit h : r) list.addView(row(h));
        if (searchingOnline) {
            TextView t = new TextView(NereyeActivity.this);
            t.setText("Online mekan aranıyor…");
            t.setTextColor(DIM);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            t.setPadding(dp(20), dp(12), 0, 0);
            list.addView(t);
        }
    }

    /** Boş sorgu: sol yarıda Ev/İş + Son Gidilenler; sağ yarıda her zaman Yıldızlılar. */
    private void showHome() {
        list.removeAllViews();
        LinearLayout chips = new LinearLayout(this);
        chips.setPadding(dp(12), dp(6), 0, dp(14));
        for (final String[] p : new String[][]{{"ev", "Ev"}, {"is", "İş"}}) {
            TextView c = button(p[1], 22);
            c.setPadding(dp(28), 0, dp(28), 0);
            c.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Intent i = new Intent(NereyeActivity.this, MainActivity.class);
                    i.putExtra("nav_key", p[0]);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    startActivity(i);
                    finish();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(56));
            lp.rightMargin = dp(12);
            chips.addView(c, lp);
        }
        list.addView(chips);
        List<AddressIndex.Hit> rec = recents();
        if (!rec.isEmpty()) {
            TextView h = new TextView(this);
            h.setText("SON GİDİLENLER");
            h.setTextColor(DIM);
            h.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            h.setLetterSpacing(0.1f);
            h.setPadding(dp(14), 0, 0, dp(6));
            list.addView(h);
            for (AddressIndex.Hit x : rec) list.addView(row(x));
        }
        refreshFavorites();
    }

    private void refreshFavorites() {
        if (favList == null) return;
        favList.removeAllViews();
        TextView fh = new TextView(this);
        fh.setText("★  YILDIZLILAR");
        fh.setTextColor(STAR);
        fh.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        fh.setLetterSpacing(0.1f);
        fh.setPadding(dp(14), dp(6), 0, dp(6));
        favList.addView(fh);
        List<AddressIndex.Hit> favs = favorites();
        if (favs.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Bir adresin yanındaki ☆ simgesine dokunarak buraya sabitle.");
            empty.setTextColor(DIM);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            empty.setPadding(dp(14), dp(12), dp(12), 0);
            favList.addView(empty);
        } else {
            for (AddressIndex.Hit x : favs) favList.addView(row(x));
        }
    }

    private List<AddressIndex.Hit> favorites() {
        return readList("fav_dest");
    }

    private final java.util.HashSet<String> favKeys = new java.util.HashSet<>();
    private boolean favKeysLoaded;

    private boolean isFavorite(AddressIndex.Hit h) {
        if (!favKeysLoaded) {
            favKeysLoaded = true;
            for (AddressIndex.Hit x : favorites()) favKeys.add(x.title + "\t" + x.sub);
        }
        return favKeys.contains(h.title + "\t" + h.sub);
    }

    private void toggleFavorite(AddressIndex.Hit h) {
        List<AddressIndex.Hit> favs = favorites();
        boolean removed = false;
        StringBuilder sb = new StringBuilder();
        for (int i = favs.size() - 1; i >= 0; i--) {
            AddressIndex.Hit x = favs.get(i);
            if (x.title.equals(h.title) && x.sub.equals(h.sub)) {
                favs.remove(i);
                removed = true;
            }
        }
        if (!removed) favs.add(0, h);
        for (int i = 0; i < favs.size(); i++) {
            AddressIndex.Hit x = favs.get(i);
            if (i > 0) sb.append('\n');
            sb.append(x.title).append('\t').append(x.sub).append('\t').append(x.lat).append('\t').append(x.lon);
        }
        prefs.edit().putString("fav_dest", sb.toString()).apply();
        favKeysLoaded = true;
        favKeys.clear();
        for (AddressIndex.Hit x : favs) favKeys.add(x.title + "\t" + x.sub);
    }

    private List<AddressIndex.Hit> recents() {
        return readList("recent_dest");
    }

    private List<AddressIndex.Hit> readList(String key) {
        ArrayList<AddressIndex.Hit> out = new ArrayList<>();
        String s = prefs.getString(key, "");
        for (String line : s.split("\n")) {
            String[] f = line.split("\t");
            if (f.length < 4) continue;
            try {
                out.add(new AddressIndex.Hit(f[0], f[1], Double.parseDouble(f[2]), Double.parseDouble(f[3]), 9));
            } catch (NumberFormatException ignored) {
                RxLog.w(ignored);
            }
        }
        return out;
    }

    private void remember(AddressIndex.Hit h) {
        StringBuilder sb = new StringBuilder();
        sb.append(h.title).append('\t').append(h.sub).append('\t').append(h.lat).append('\t').append(h.lon);
        int k = 1;
        for (AddressIndex.Hit x : recents()) {
            if (x.title.equals(h.title) && x.sub.equals(h.sub)) continue;
            if (k++ >= 8) break;
            sb.append('\n').append(x.title).append('\t').append(x.sub).append('\t').append(x.lat).append('\t').append(x.lon);
        }
        prefs.edit().putString("recent_dest", sb.toString()).apply();
    }

    private void pick(AddressIndex.Hit h) {
        remember(h);
        Intent i = new Intent(this, MainActivity.class);
        i.putExtra("nav_ll", String.format(Locale.US, "%.6f,%.6f", h.lat, h.lon));
        i.putExtra("nav_name", h.title);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(i);
        finish();
    }

    private View row(final AddressIndex.Hit h) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(6), dp(16), dp(6));
        StateListDrawable s = new StateListDrawable();
        GradientDrawable dn = new GradientDrawable();
        dn.setColor(ROWDN);
        dn.setCornerRadius(dp(14));
        s.addState(new int[]{android.R.attr.state_pressed}, dn);
        s.addState(new int[]{}, new android.graphics.drawable.ColorDrawable(0));
        r.setBackground(s);
        r.setMinimumHeight(dp(64));
        r.addView(new Pin(this, h.type), new LinearLayout.LayoutParams(dp(52), dp(44)));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(h.title);
        t.setTextColor(TXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        t.setSingleLine(true);
        String distStr = null;
        if (h.km >= 0) {
            distStr = h.km < 1.0 ? Math.round(h.km * 1000) + " m"
                    : (h.km < 10 ? String.format(Locale.GERMANY, "%.1f km", h.km) : Math.round(h.km) + " km");
        }
        TextView st = new TextView(this);
        st.setText(distStr != null ? (h.sub.isEmpty() ? distStr : h.sub + "  •  " + distStr) : h.sub);
        st.setTextColor(DIM);
        st.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        st.setSingleLine(true);
        tx.addView(t);
        tx.addView(st);
        r.addView(tx, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        if (distStr != null) {
            TextView km = new TextView(this);
            km.setText(distStr);
            km.setTextColor(ACC);
            km.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
            km.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            r.addView(km);
        }
        if (h.type != 9) {
            TextView fill = button("↘", 20);
            fill.setTextColor(ACC);
            fill.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    String txt = h.title + " ";
                    q.setText(txt);
                    q.setSelection(txt.length());
                    q.requestFocus();
                }
            });
            LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(dp(50), dp(46));
            fp.leftMargin = dp(8);
            r.addView(fill, fp);
        }
        final TextView star = new TextView(this);
        final boolean[] fav = {isFavorite(h)};
        star.setText(fav[0] ? "★" : "☆");
        star.setTextColor(fav[0] ? STAR : DIM);
        star.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        star.setGravity(Gravity.CENTER);
        star.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                toggleFavorite(h);
                fav[0] = !fav[0];
                star.setText(fav[0] ? "★" : "☆");
                star.setTextColor(fav[0] ? STAR : DIM);
                refreshFavorites();
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(56), dp(56));
        slp.leftMargin = dp(8);
        r.addView(star, slp);
        r.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pick(h);
            }
        });
        View sep = new View(this);
        sep.setBackgroundColor(LINE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(r);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        lp.leftMargin = dp(80);
        box.addView(sep, lp);
        return box;
    }

    private TextView button(String text, int sp) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(TXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER);
        StateListDrawable s = new StateListDrawable();
        GradientDrawable dn = new GradientDrawable();
        dn.setColor(FAVDN);
        dn.setCornerRadius(dp(16));
        GradientDrawable nm = new GradientDrawable();
        nm.setColor(CARD);
        nm.setCornerRadius(dp(16));
        s.addState(new int[]{android.R.attr.state_pressed}, dn);
        s.addState(new int[]{}, nm);
        t.setBackground(s);
        return t;
    }

    /** Sonuç simgesi: adres turkuaz iğne, sokak gri, yerleşim yeşil, son gidilen saat. */
    static final class Pin extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int type;

        Pin(Context c, int t) {
            super(c);
            type = t;
        }

        @Override
        protected void onDraw(Canvas c) {
            float d = getResources().getDisplayMetrics().density, cx = getWidth() / 2f, cy = getHeight() / 2f;
            Ufuk.Pal up = Ufuk.enabled(getContext()) ? Ufuk.pal(getContext()) : null;
            int col = type == 0 ? (up != null ? up.acc : 0xFF8FE9FF) : type == 2 ? 0xFF3FB37F : type == 9 ? 0xFFB9C2D0 : 0xFF6B7585;
            p.setColor((col & 0x00FFFFFF) | 0x26000000);
            c.drawCircle(cx, cy, 22 * d, p);
            p.setColor(col);
            if (type == 9) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2.4f * d);
                c.drawCircle(cx, cy, 10 * d, p);
                c.drawLine(cx, cy, cx, cy - 6 * d, p);
                c.drawLine(cx, cy, cx + 5 * d, cy + 2 * d, p);
                p.setStyle(Paint.Style.FILL);
            } else {
                c.drawCircle(cx, cy - 3 * d, 8 * d, p);
                android.graphics.Path path = new android.graphics.Path();
                path.moveTo(cx - 7 * d, cy);
                path.lineTo(cx + 7 * d, cy);
                path.lineTo(cx, cy + 12 * d);
                path.close();
                c.drawPath(path, p);
                p.setColor(up != null ? (up.dark ? up.ground : up.skyBot) : 0xFF0A0C10);
                c.drawCircle(cx, cy - 3 * d, 3.2f * d, p);
            }
        }
    }
}
