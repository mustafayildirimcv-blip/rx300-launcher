package tr.rx300.launcher;

/** Münih ve çevresi park yerleri (kullanıcının verdiği liste, 4 Ara 2026). tür: 0 P+R, 1 ücretli, 2 mağaza (ücretsiz süreli). */
final class ParkData {
    static final int PR = 0, PAID = 1, SHOP = 2, FREE = 3; // FREE: OSM'den ücretsiz herkese açık otopark (süreli ya da levhada)

    static final Object[][] ROWS = {
            {0, "P+R Parkhaus Fröttmaning", "Werner-Heisenberg-Allee 21, 80939 München", "Ücretli (1,50 € - 10,00 €/gün)", 48.21190, 11.61740},
            {0, "P+R Studentenstadt", "Ungererstraße 214, 80805 München", "Ücretli (1,50 €/gün)", 48.18350, 11.60790},
            {0, "P+R Kieferngarten", "Kieferngartenstraße 14, 80939 München", "Ücretli (1,50 €/gün)", 48.20380, 11.61320},
            {0, "P+R Freimann", "Heinrich-Groh-Straße, 80805 München", "Ücretli (1,50 €/gün)", 48.19170, 11.61460},
            {0, "P+R Alte Heide", "Ungererstraße 135, 80805 München", "Ücretli (1,50 €/gün)", 48.17860, 11.60290},
            {0, "P+R Garching-Hochbrück", "Daimlerstraße, 85748 Garching bei München", "Ücretli (1,00 €/gün)", 48.24890, 11.63110},
            {0, "P+R Garching-Forschungszentrum", "Boltzmannstraße, 85748 Garching bei München", "Ücretli (1,00 €/gün)", 48.26490, 11.67130},
            {0, "P+R Feldmoching", "Dülferstraße 69, 80995 München", "Ücretli (1,50 €/gün)", 48.21430, 11.54190},
            {0, "P+R Oberschleißheim", "Bahnhofstraße, 85764 Oberschleißheim", "Ücretli / MVV tarifesi", 48.25460, 11.55420},
            {0, "P+R Unterschleißheim", "Rathausplatz, 85716 Unterschleißheim", "Ücretli / MVV tarifesi", 48.27470, 11.57360},
            {0, "P+R Lohhof", "Südliche Ingolstädter Str., 85716 Unterschleißheim", "Ücretli / MVV tarifesi", 48.28560, 11.58440},
            {0, "P+R Moosach", "Bunzlauer Straße, 80992 München", "Ücretli (1,50 €/gün)", 48.18030, 11.50670},
            {0, "P+R Westfriedhof", "Orpheusstraße, 80992 München", "Ücretli (1,50 €/gün)", 48.17060, 11.52840},
            {0, "P+R Olympiazentrum", "Helene-Mayer-Ring 3, 80809 München", "Ücretli (1,50 €/gün)", 48.17990, 11.55530},
            {0, "P+R Oberwiesenfeld", "Moosacher Straße 95, 80809 München", "Ücretli (1,50 €/gün)", 48.18620, 11.54260},
            {0, "P+R Allach (Oertelplatz)", "Oertelplatz, 80999 München", "Ücretli (1,50 €/gün)", 48.18990, 11.46730},
            {0, "P+R Karlsfeld", "Allacher Straße, 85757 Karlsfeld", "Ücretli / MVV tarifesi", 48.21940, 11.46580},
            {0, "P+R Dachau Bahnhof", "Frühlingstraße, 85221 Dachau", "Ücretli / MVV tarifesi", 48.25410, 11.44410},
            {0, "P+R Pasing (Nord/Kaflerstraße)", "Kaflerstraße, 81241 München", "Ücretli (1,50 €/gün)", 48.15120, 11.46190},
            {0, "P+R Langwied", "Bergsonstraße, 81245 München", "Ücretli (1,50 €/gün)", 48.16360, 11.41620},
            {0, "P+R Lochhausen", "Schussenrieder Straße, 81249 München", "Ücretli (1,50 €/gün)", 48.17440, 11.40680},
            {0, "P+R Aubing", "Ubostraße, 81245 München", "Ücretli (1,50 €/gün)", 48.15410, 11.41430},
            {0, "P+R Neuaubing", "Brunhamstraße, 81249 München", "Ücretli (1,50 €/gün)", 48.14190, 11.42580},
            {0, "P+R Freiham", "Bodenseestraße, 81249 München", "Ücretli (1,50 €/gün)", 48.13280, 11.40450},
            {0, "P+R Westkreuz", "Friedrichshafener Straße, 81243 München", "Ücretli (1,50 €/gün)", 48.14860, 11.44260},
            {0, "P+R Heimeranplatz / Garmischer Straße", "Garmischer Str. 19, 81373 München", "Ücretli (1,50 €/gün)", 48.13320, 11.53370},
            {0, "P+R Harras", "Albert-Roßhaupter-Straße, 81369 München", "Ücretli (1,50 €/gün)", 48.11730, 11.53640},
            {0, "P+R Holzapfelkreuth", "Guardinistraße, 81375 München", "Ücretli (1,50 €/gün)", 48.11650, 11.50190},
            {0, "P+R Klinikum Großhadern", "Sauerbruchstraße 48, 81377 München", "Ücretli (1,50 €/gün)", 48.11440, 11.47420},
            {0, "P+R Fürstenried West", "Neurieder Straße 2, 81475 München", "Ücretli (1,50 €/gün)", 48.08820, 11.48110},
            {0, "P+R Solln", "Friedastraße, 81479 München", "Ücretli (1,50 €/gün)", 48.07720, 11.52280},
            {0, "P+R Siemenswerke", "Baierbrunner Straße, 81379 München", "Ücretli (1,50 €/gün)", 48.09420, 11.53260},
            {0, "P+R Mangfallplatz", "Naupliastraße, 81547 München", "Ücretli (1,50 €/gün)", 48.09890, 11.58190},
            {0, "P+R Neuperlach Süd", "Carl-Wery-Straße 33, 81739 München", "Ücretli (1,50 €/gün)", 48.08880, 11.64540},
            {0, "P+R Michaelibad", "Heinrich-Wieland-Straße, 81735 München", "Ücretli (1,50 €/gün)", 48.11850, 11.63190},
            {0, "P+R Innsbrucker Ring", "Innsbrucker Ring, 81669 München", "Ücretli (1,50 €/gün)", 48.12060, 11.61920},
            {0, "P+R Trudering Nord & Süd", "Birthälmerstraße, 81829 München", "Ücretli (1,50 €/gün)", 48.12730, 11.66390},
            {0, "P+R Parkhaus Messestadt Ost", "Willy-Brandt-Allee 11, 81829 München", "Ücretli (1,50 €/gün, fuar hariç)", 48.13430, 11.70480},
            {0, "P+R Riem", "Galopperstraße, 81829 München", "Ücretli (1,50 €/gün)", 48.14250, 11.67890},
            {0, "P+R Daglfing", "Burgauerstraße, 81929 München", "Ücretli (1,50 €/gün)", 48.14960, 11.64910},
            {0, "P+R Englschalking", "Ostpreußenstraße, 81927 München", "Ücretli (1,50 €/gün)", 48.15780, 11.64760},
            {0, "P+R Johanneskirchen", "Freischützstraße, 81929 München", "Ücretli (1,50 €/gün)", 48.16950, 11.64620},
            {0, "P+R Unterföhring", "Bahnhofstraße, 85774 Unterföhring", "Ücretli / MVV tarifesi", 48.18890, 11.64580},
            {0, "P+R Ismaning", "Bahnhofplatz, 85737 Ismaning", "Ücretli / MVV tarifesi", 48.22580, 11.68360},
            {1, "Tiefgarage Stachus", "Herzog-Wilhelm-Straße 11, 80331 München", "Ücretli", 48.13810, 11.56580},
            {1, "CONTIPARK Tiefgarage Marienplatz", "Rindermarkt 16, 80331 München", "Ücretli", 48.13630, 11.57390},
            {1, "City-Parkhaus Färbergraben", "Färbergraben 5, 80331 München", "Ücretli", 48.13760, 11.57070},
            {1, "Operngarage", "Max-Joseph-Platz 4, 80539 München", "Ücretli", 48.14010, 11.57840},
            {1, "Bavaria Parkgaragen Hofbräuhaus", "Thomas-Wimmer-Ring 9, 80539 München", "Ücretli", 48.13690, 11.58240},
            {1, "Parkhaus Oberpollinger", "Maxburgstraße 7, 80333 München", "Ücretli", 48.13960, 11.56810},
            {1, "Parkhaus Schrannenhalle", "Prälat-Zistl-Straße 3, 80331 München", "Ücretli", 48.13450, 11.57540},
            {1, "Tiefgarage Am Viktualienmarkt", "Frauenstraße 12, 80469 München", "Ücretli", 48.13510, 11.57810},
            {1, "Parkhaus Hirmer", "Kaufingerstraße 28, 80331 München", "Ücretli", 48.13790, 11.57190},
            {1, "Tiefgarage Fünf Höfe", "Salvatorstraße 3, 80333 München", "Ücretli", 48.14060, 11.57480},
            {1, "Parkhaus Salvatorgarage", "Salvatorplatz 1, 80333 München", "Ücretli", 48.14110, 11.57420},
            {1, "Parkhaus Rindermarkt", "Rindermarkt 16, 80331 München", "Ücretli", 48.13610, 11.57360},
            {1, "Tiefgarage Hauptbahnhof Nord", "Arnulfstraße 3, 80335 München", "Ücretli", 48.14150, 11.55820},
            {1, "Parkhaus Hauptbahnhof Süd", "Bayerstraße 10A, 80335 München", "Ücretli", 48.13920, 11.55940},
            {1, "Parkhaus Elisenhof", "Luitpoldstraße 3, 80335 München", "Ücretli", 48.14140, 11.56120},
            {1, "Tiefgarage Karlsplatz / Galeria", "Karlsplatz 21, 80335 München", "Ücretli", 48.13880, 11.56510},
            {1, "Parkhaus Marsstraße", "Marsstraße 17, 80335 München", "Ücretli", 48.14320, 11.55580},
            {1, "Parkhaus Hirtenstraße", "Hirtenstraße 14, 80335 München", "Ücretli", 48.14240, 11.56040},
            {1, "Tiefgarage Klinikum Innenstadt", "Ziemssenstraße 1, 80336 München", "Ücretli", 48.13320, 11.56150},
            {1, "Parkhaus Deutsches Theater", "Schwanthalerstraße 13, 80336 München", "Ücretli", 48.13690, 11.56290},
            {1, "Tiefgarage Alte Akademie", "Neuhauser Straße 8, 80333 München", "Ücretli", 48.13840, 11.57010},
            {1, "Parkhaus Karstadt Bahnhofplatz", "Schützenstraße 5, 80335 München", "Ücretli", 48.13980, 11.56220},
            {1, "Tiefgarage Königsplatz / Lenbachhaus", "Luisenstraße 33, 80333 München", "Ücretli", 48.14680, 11.56380},
            {1, "Tiefgarage TU München / Pinakotheken", "Theresienstraße 90, 80333 München", "Ücretli", 48.14890, 11.56810},
            {1, "Parkhaus Amalienpassage", "Türkenstraße 84, 80799 München", "Ücretli", 48.15260, 11.57780},
            {1, "Tiefgarage Münchner Freiheit", "Feilitzschstraße 8, 80802 München", "Ücretli", 48.16180, 11.58690},
            {1, "Parkhaus Schwabinger Tor", "Leopoldstraße 156, 80804 München", "Ücretli", 48.17010, 11.58610},
            {1, "Parkhaus Karstadt Schwabing", "Feilitzschstraße 1, 80802 München", "Ücretli", 48.16140, 11.58580},
            {1, "Tiefgarage Hohenzollernplatz", "Hohenzollernplatz, 80796 München", "Ücretli", 48.16160, 11.56890},
            {1, "Parkdeck Olympiapark", "Spiridon-Louis-Ring 27, 80809 München", "Ücretli", 48.17540, 11.55120},
            {1, "Parkhaus BMW Welt", "Am Olympiapark 1, 80809 München", "Ücretli", 48.17680, 11.55620},
            {1, "Parkhaus Olympia-Einkaufszentrum (OEZ)", "Hanauer Straße 68, 80993 München", "Ücretli", 48.18310, 11.53180},
            {1, "Tiefgarage Rotkreuzplatz", "Nymphenburger Straße 146, 80634 München", "Ücretli", 48.15280, 11.53290},
            {1, "Tiefgarage Donnersbergerbrücke / Arnulfpark", "Erika-Mann-Straße 21, 80636 München", "Ücretli", 48.14360, 11.53890},
            {1, "Tiefgarage Forum Schwanthalerhöhe", "Theresienhöhe 5, 80339 München", "Ücretli", 48.13640, 11.54320},
            {1, "Parkhaus Hirschgarten", "Friedenheimer Brücke 20, 80639 München", "Ücretli", 48.14450, 11.51980},
            {1, "Parkhaus Pasing Arcaden", "Pasinger Bahnhofsplatz 5, 81241 München", "Ücretli", 48.14940, 11.46220},
            {1, "Tiefgarage Pasinger Marienplatz", "Bäckerstraße 3, 81241 München", "Ücretli", 48.14620, 11.45960},
            {1, "Tiefgarage Gasteig HP8", "Hans-Preißinger-Straße 8, 81379 München", "Ücretli", 48.11820, 11.55680},
            {1, "Tiefgarage Motorama / Rosenheimer Platz", "Rosenheimer Straße 30, 81669 München", "Ücretli", 48.12920, 11.59120},
            {1, "Tiefgarage Hofbräukeller / Wiener Platz", "Innere Wiener Straße 19, 81667 München", "Ücretli", 48.13420, 11.59560},
            {1, "Tiefgarage Ostbahnhof / Werksviertel", "Atelierstraße 1, 81671 München", "Ücretli", 48.12580, 11.60540},
            {1, "Parkhaus Plaza / Werksviertel", "Friedenstraße 22, 81671 München", "Ücretli", 48.12460, 11.60420},
            {1, "Tiefgarage Einstein / Haidhausen", "Einsteinstraße 130, 81675 München", "Ücretli", 48.13480, 11.61320},
            {1, "Tiefgarage Arabellapark", "Arabellastraße 5, 81925 München", "Ücretli", 48.15160, 11.61980},
            {1, "Parkhaus Riem Arcaden", "Willy-Brandt-Platz 5, 81829 München", "Ücretli", 48.13260, 11.69180},
            {1, "Parkhaus Messe München West", "Paul-Henri-Spaak-Straße, 81829 München", "Ücretli", 48.13760, 11.69380},
            {1, "Parkhaus pep Einkaufscenter Neuperlach", "Ollenhauerstraße 6, 81737 München", "Ücretli", 48.10240, 11.64680},
            {1, "Tiefgarage Deutsches Museum", "Museumsinsel 1, 80538 München", "Ücretli", 48.13010, 11.58350},
            {1, "Tiefgarage Nockherberg", "Hochstraße 77, 81541 München", "Ücretli", 48.12180, 11.58240},
            {1, "Parkhaus Allianz Arena (P1-P3)", "Werner-Heisenberg-Allee 25, 80939 München", "Ücretli", 48.21880, 11.62470},
            {1, "Parkhaus Euro-Industriepark (MIRA)", "Schleißheimer Straße 506, 80933 München", "Ücretli", 48.21210, 11.56250},
            {2, "IKEA München-Eching", "Heisenbergstraße 14, 85386 Eching", "180 dk ücretsiz", 48.29340, 11.63730},
            {2, "IKEA München-Brunnthal", "Brunnthaler Str. 1, 82024 Taufkirchen", "180 dk ücretsiz", 48.03420, 11.63710},
            {2, "Lidl München-Maxvorstadt (Elisenhof)", "Elisenstraße 3, 80335 München", "60 dk ücretsiz", 48.14120, 11.56180},
            {2, "Lidl München-Neuhausen (Hackerbrücke)", "Hackerbrücke 4, 80335 München", "60 dk ücretsiz", 48.14190, 11.54770},
            {2, "Lidl München-Moosach", "Dachauer Straße 276, 80992 München", "90 dk ücretsiz", 48.17420, 11.52210},
            {2, "Lidl München-Freimann", "Ingolstädter Straße 172, 80939 München", "90 dk ücretsiz", 48.20450, 11.59240},
            {2, "Lidl München-Sendling", "Plinganserstraße 142, 81369 München", "90 dk ücretsiz", 48.10620, 11.53980},
            {2, "Lidl München-Berg am Laim", "Kreillerstraße 63, 81673 München", "90 dk ücretsiz", 48.12460, 11.63520},
            {2, "Lidl Oberschleißheim", "Sonnenstraße 13, 85764 Oberschleißheim", "90 dk ücretsiz", 48.25360, 11.56810},
            {2, "ALDI SÜD München-Milbertshofen", "Frankfurter Ring 19, 80807 München", "90 dk ücretsiz", 48.18720, 11.56880},
            {2, "ALDI SÜD München-Maxvorstadt", "Rundfunkplatz 4, 80335 München", "60 dk ücretsiz", 48.14240, 11.55350},
            {2, "ALDI SÜD München-Laim", "Landsberger Straße 185, 80687 München", "90 dk ücretsiz", 48.14140, 11.51420},
            {2, "ALDI SÜD München-Giesing", "Chiemgaustraße 116, 81549 München", "90 dk ücretsiz", 48.10780, 11.60120},
            {2, "ALDI SÜD München-Pasing", "Bodenseestraße 113, 81243 München", "90 dk ücretsiz", 48.14650, 11.44520},
            {2, "ALDI SÜD Oberschleißheim", "Sonnenstraße 11, 85764 Oberschleißheim", "90 dk ücretsiz", 48.25350, 11.56750},
            {2, "REWE Center Bogenhausen", "Rosenkavalierplatz 5, 81925 München", "90 dk ücretsiz", 48.15110, 11.61860},
            {2, "REWE München-Laim", "Fürstenrieder Straße 49, 80686 München", "90 dk ücretsiz", 48.13620, 11.50380},
            {2, "REWE München-Moosach", "Pelkovenstraße 148, 80992 München", "90 dk ücretsiz", 48.18190, 11.51450},
            {2, "REWE München-Trudering", "Wasserburger Landstraße 226, 81827 München", "90 dk ücretsiz", 48.11780, 11.67680},
            {2, "REWE Unterschleißheim", "Emmy-Noether-Ring 38, 85716 Unterschleißheim", "90 dk ücretsiz", 48.27360, 11.56710},
            {2, "E center Hasenbergl", "Blodigstraße 6, 80933 München", "90 dk ücretsiz", 48.21310, 11.55940},
            {2, "EDEKA Türkyilmaz Freimann", "Heidemannstraße 15-17, 80939 München", "90 dk ücretsiz", 48.20390, 11.58910},
            {2, "EDEKA Simmel Unterhaching", "Biberger Straße 93, 82008 Unterhaching", "120 dk ücretsiz", 48.06720, 11.62140},
            {2, "EDEKA Ernst Garching", "Parkring 37, 85748 Garching bei München", "90 dk ücretsiz", 48.24830, 11.63050},
            {2, "PENNY Am Lerchenauer See", "Franz-Fackler-Straße 3, 80995 München", "90 dk ücretsiz", 48.19870, 11.54220},
            {2, "PENNY Neuherbergstraße", "Neuherbergstraße 110, 80937 München", "90 dk ücretsiz", 48.21140, 11.58310},
            {2, "PENNY München-Sendling", "Boschetsrieder Straße 67, 81379 München", "90 dk ücretsiz", 48.10140, 11.53180},
            {2, "Netto Marken-Discount Feldmoching", "Lerchenauer Str. 160, 80935 München", "90 dk ücretsiz", 48.19120, 11.54920},
            {2, "Netto Marken-Discount Milbertshofen", "Milbertshofener Str. 9, 80807 München", "90 dk ücretsiz", 48.18390, 11.56450},
            {2, "Netto Marken-Discount Ramersdorf", "Rosenheimer Straße 214, 81669 München", "90 dk ücretsiz", 48.11720, 11.60850},
            {2, "Kaufland München-Freimann (SUMA Center)", "Margot-Kalinke-Straße 4, 80939 München", "90 dk ücretsiz", 48.20310, 11.60670},
            {2, "Kaufland München-Am Hart (MIRA EKZ)", "Schleißheimer Str. 506, 80933 München", "90 dk ücretsiz", 48.21210, 11.56250},
            {2, "Kaufland München-Moosach", "Bunzlauer Pl. 5-7, 80992 München", "90 dk ücretsiz", 48.18060, 11.50820},
            {2, "Kaufland München-Berg am Laim", "Berg-am-Laim-Straße 117, 81673 München", "90 dk ücretsiz", 48.12880, 11.63150},
            {2, "Kaufland München-Neuperlach", "Ollenhauerstraße 6, 81737 München", "90 dk ücretsiz", 48.10210, 11.64720},
            {2, "hagebaumarkt München Nord", "Lerchenauer Str. 134, 80809 München", "120 dk ücretsiz", 48.18680, 11.55150},
            {2, "hagebaumarkt München Süd", "Meglingerstraße 31, 81477 München", "120 dk ücretsiz", 48.09340, 11.52220},
            {2, "hagebaumarkt Unterhaching", "Grünwalder Weg 32, 82008 Unterhaching", "120 dk ücretsiz", 48.05980, 11.60840},
            {2, "BAUHAUS München-Freimann", "Maria-Probst-Straße 50, 80939 München", "120 dk ücretsiz", 48.20360, 11.60850},
            {2, "BAUHAUS München-Laim", "Landsberger Str. 175-179, 80687 München", "120 dk ücretsiz", 48.14160, 11.51650},
            {2, "HORNBACH München-Fröttmaning", "Muthmannstraße 4, 80939 München", "120 dk ücretsiz", 48.20640, 11.61770},
            {2, "HORNBACH München-Freiham", "Hans-Steinkohl-Straße 30, 81249 München", "120 dk ücretsiz", 48.13690, 11.40980},
            {2, "OBI Markt München-Westend", "Westendstraße 221, 80686 München", "120 dk ücretsiz", 48.13420, 11.51940},
            {2, "OBI Markt München-Daglfing", "Riemer Str. 199, 81929 München", "120 dk ücretsiz", 48.14780, 11.65620},
            {2, "OBI Markt München-Trudering", "Schwablhofstraße 6, 81827 München", "120 dk ücretsiz", 48.11660, 11.68520},
            {2, "OBI Markt München-Neuaubing", "Am Gleisdreieck 8, 81243 München", "120 dk ücretsiz", 48.14560, 11.43910},
            {2, "OBI Markt Haar", "Hans-Stießberger-Straße 2, 85540 Haar", "120 dk ücretsiz", 48.10950, 11.72140},
            {2, "toom Baumarkt München-Haidhausen", "Grillparzerstraße 20, 81675 München", "90 dk ücretsiz", 48.13880, 11.60880},
            {2, "toom Baumarkt München-Moosach", "Allacher Str. 80, 80997 München", "90 dk ücretsiz", 48.17950, 11.49810},
            {2, "toom Baumarkt München-Neuaubing", "Bodenseestr. 207, 81243 München", "90 dk ücretsiz", 48.14520, 11.43480},
            {2, "dm-drogerie markt Oberschleißheim", "Sonnenstraße 15, 85764 Oberschleißheim", "90 dk ücretsiz", 48.25370, 11.56860},
            {2, "dm-drogerie markt MIRA Einkaufszentrum", "Schleißheimer Str. 506, 80933 München", "90 dk ücretsiz", 48.21210, 11.56250},
            {2, "dm-drogerie markt Einstein / Haidhausen", "Einsteinstraße 130, 81675 München", "90 dk ücretsiz", 48.13480, 11.61320},
            {2, "ROSSMANN Forum Schwanthalerhöhe", "Theresienhöhe 12, 80339 München", "60 dk ücretsiz", 48.13640, 11.54320},
            {2, "ROSSMANN Freimann (SUMA Center)", "Margot-Kalinke-Straße 4, 80939 München", "90 dk ücretsiz", 48.20310, 11.60670},
            {2, "ROSSMANN Pasing Arcaden", "Pasinger Bahnhofsplatz 5, 81241 München", "60 dk ücretsiz", 48.14940, 11.46220},
    };

    /** Bir kademede en yakın yer bu mesafeden uzaksa sonraki kademeye geçilir (km). */
    static final double TIER_MAX_KM = 10;

    /** Sesli "park" için sıra: 0 ücretsiz (mağaza + OSM ücretsiz), 1 P+R, 2 ücretli. */
    static int rank(int type) {
        return type == SHOP || type == FREE ? 0 : type == PR ? 1 : 2;
    }

    // ---- Tüm veri: kullanıcının listesi (ROWS) + OSM'den ücretsiz otoparklar (res/raw/park_osm.txt, yüklenince)
    private static volatile Object[][] all = ROWS;

    static Object[][] all() {
        return all;
    }

    /** OSM listesini oku (satır: tür \t ad \t adres \t kural \t enlem \t boylam; # yorum). */
    static synchronized void load(java.io.InputStream in) throws java.io.IOException {
        if (all != ROWS) return;
        java.util.ArrayList<Object[]> l = new java.util.ArrayList<>(java.util.Arrays.asList(ROWS));
        java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(in, "UTF-8"));
        String line;
        while ((line = r.readLine()) != null) {
            if (line.isEmpty() || line.charAt(0) == '#') continue;
            String[] f = line.split("\t", -1);
            if (f.length < 6) continue;
            try {
                l.add(new Object[]{Integer.parseInt(f[0]), f[1], f[2], f[3], Double.parseDouble(f[4]), Double.parseDouble(f[5])});
            } catch (NumberFormatException ignored) {
            }
        }
        all = l.toArray(new Object[0][]);
    }

    /** Önceliğe göre seçilen park yeri (ilk 3'ün ilki). */
    static Object[] best(double lat, double lon) {
        return top(lat, lon, 1).get(0);
    }

    /**
     * Öncelik sırasına göre ilk n yer: önce 10 km içindeki ücretsizler (yakından uzağa), sonra P+R, sonra ücretli;
     * en sonda 10 km dışındakiler mesafeye göre.
     */
    static java.util.List<Object[]> top(final double lat, final double lon, int n) {
        java.util.ArrayList<Object[]> l = new java.util.ArrayList<>(java.util.Arrays.asList(all));
        java.util.Collections.sort(l, new java.util.Comparator<Object[]>() {
            @Override
            public int compare(Object[] x, Object[] y) {
                double dx = dist(lat, lon, (Double) x[4], (Double) x[5]), dy = dist(lat, lon, (Double) y[4], (Double) y[5]);
                int tx = dx <= TIER_MAX_KM ? rank((Integer) x[0]) : 9, ty = dy <= TIER_MAX_KM ? rank((Integer) y[0]) : 9;
                return tx != ty ? Integer.compare(tx, ty) : Double.compare(dx, dy);
            }
        });
        return l.subList(0, Math.min(n, l.size()));
    }

    /** İki nokta arası kuş uçuşu mesafe (km). */
    static double dist(double la1, double lo1, double la2, double lo2) {
        double r = 6371, dLa = Math.toRadians(la2 - la1), dLo = Math.toRadians(lo2 - lo1);
        double a = Math.sin(dLa / 2) * Math.sin(dLa / 2)
                + Math.cos(Math.toRadians(la1)) * Math.cos(Math.toRadians(la2)) * Math.sin(dLo / 2) * Math.sin(dLo / 2);
        return r * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private ParkData() {
    }
}
