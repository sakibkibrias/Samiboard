package com.sami.keyboard;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.*;
import java.util.*;

/**
 * World-language catalog for Samiboard.
 * Each language has a real key layout (rows of space-separated key tokens,
 * rows split by '|'). The last row automatically gets Shift + Delete.
 * shiftRows (optional) replaces rows while Shift/Caps is active; Latin and
 * cased scripts without shiftRows uppercase via Character case mapping.
 * dictUrl (optional) is a free frequency wordlist (hermitdave/FrequencyWords,
 * MIT) the user can download in-app for suggestions; null = no pack.
 */
public class Languages {
    public static class Lang {
        public final String code, name, nativeName, rows, shiftRows, locale, dictUrl, note;
        public final boolean rtl, latin;
        Lang(String code, String name, String nativeName, String rows, String shiftRows,
             boolean rtl, boolean latin, String locale, String dictUrl, String note) {
            this.code = code; this.name = name; this.nativeName = nativeName;
            this.rows = rows; this.shiftRows = shiftRows; this.rtl = rtl; this.latin = latin;
            this.locale = locale; this.dictUrl = dictUrl; this.note = note;
        }
        Lang(String code, String name, String nativeName, String rows,
             boolean rtl, boolean latin, String locale, String dictUrl, String note) {
            this(code, name, nativeName, rows, null, rtl, latin, locale, dictUrl, note);
        }
        public String spaceLabel() {
            if (code.equals("en")) return "English";
            if (code.equals("bn-avro")) return "\u09ac\u09be\u0982\u09b2\u09be (Avro)";
            return nativeName;
        }
    }

    private static String dict(String year, String c) {
        return "https://raw.githubusercontent.com/hermitdave/FrequencyWords/master/content/"
                + year + "/" + c + "/" + c + "_50k.txt";
    }
    private static final String QWERTY = "q w e r t y u i o p|a s d f g h j k l|z x c v b n m";

    public static final Lang[] ALL = {
        // English first: default, always shown at the top.
        new Lang("en", "English", "English", QWERTY, null, false, true, "en-US", dict("2018","en"), "Built-in dictionary + spelling"),
        new Lang("bn-avro", "Bangla (Avro)", "\u09ac\u09be\u0982\u09b2\u09be", QWERTY, null, false, true, "bn-BD", dict("2018","bn"), "Type English letters, get Bangla"),
        new Lang("bn", "Bangla", "\u09ac\u09be\u0982\u09b2\u09be",
            "\u09a6 \u09a4 \u09b9 \u09a8 \u09ac \u09ae \u0986 \u0987 \u0993 \u09aa|\u09b0 \u0995 \u09b8 \u09b2 \u0997 \u09ac \u09be \u09bf \u09c1 \u09c2|\u09b6 \u09a7 \u09a5 \u09a0 \u09ad \u09a3 \u09c7 \u09cb \u09cd \u0981",
            "\u09a6 \u09a4 \u09b9 \u09a8 \u09ac \u09ae \u098f \u0990 \u0994 \u09ab|\u09dc \u0996 \u09b7 \u09b2 \u0998 \u09ad \u09be \u09c0 \u09c2 \u09ce|\u09b8 \u09a7 \u09a5 \u09a0 \u09ad \u099e \u09c8 \u09cc \u09cd \u0983",
            false, false, "bn-BD", dict("2018","bn"), "Bangla script layout"),
        new Lang("hi", "Hindi", "\u0939\u093f\u0928\u094d\u0926\u0940",
            "\u0926 \u0924 \u0939 \u0928 \u092c \u092e \u0905 \u0907 \u0913 \u092a|\u0930 \u0915 \u0938 \u0932 \u0917 \u092c \u093e \u093f \u0941 \u0942|\u0936 \u0927 \u0925 \u0920 \u092d \u0923 \u0947 \u094b \u094d \u0901",
            "\u0926 \u0924 \u0939 \u0928 \u092c \u092e \u090f \u0910 \u0914 \u092b|\u0921\u093c \u0916 \u0937 \u0932 \u0918 \u092d \u093e \u0940 \u0942 \u0924\u094d\u0930|\u0938 \u0927 \u0925 \u0920 \u092d \u091e \u0948 \u094c \u094d \u0903",
            false, false, "hi-IN", dict("2016","hi"), "Devanagari layout"),
        new Lang("ar", "Arabic", "\u0627\u0644\u0639\u0631\u0628\u064a\u0629",
            "\u0636 \u0635 \u062b \u0642 \u0641 \u063a \u0639 \u0647 \u062e \u062d \u062c \u062f|\u0634 \u0633 \u064a \u0628 \u0644 \u0627 \u062a \u0646 \u0645 \u0643 \u0637|\u0626 \u0621 \u0624 \u0631 \u0649 \u0629 \u0648 \u0632 \u0638",
            "\u064e \u064b \u064f \u064c \u064d \u0650 \u0650 \u0651 \u0652 \u0653 \u0654 \u0655|\u0656 \u0657 \u0658 \u0659 \u065a \u065b \u065c \u065d \u065e \u065f \u0670|\u060c \u061b \u061f \u066b \u066c \u0640 \u00ab \u00bb \u2013",
            true, false, "ar-SA", dict("2018","ar"), "Arabic layout (RTL)"),
        new Lang("ur", "Urdu", "\u0627\u0631\u062f\u0648",
            "\u0642 \u0648 \u0639 \u0631 \u062a \u06d2 \u0627 \u067e \u06c1 \u06be|\u0622 \u0633 \u062f \u0641 \u06af \u062d \u062c \u06a9 \u0644|\u0632 \u062e \u0686 \u0679 \u0628 \u0646 \u0645 \u06d4",
            "\u0642 \u0648 \u0639 \u0691 \u0679 \u06d2 \u0627 \u067e \u06c1 \u06be|\u0622 \u0634 \u0688 \u0641 \u063a \u062d \u0636 \u06a9 \u0644|\u0630 \u0698 \u0686 \u0679 \u0628 \u0646 \u0645 \u06d4",
            true, false, "ur-PK", null, "Urdu layout (RTL) \u00b7 no dictionary pack"),
        new Lang("fa", "Persian", "\u0641\u0627\u0631\u0633\u06cc",
            "\u0636 \u0635 \u062b \u0642 \u0641 \u063a \u0639 \u0647 \u062e \u062d \u062c \u0686|\u0634 \u0633 \u06cc \u0628 \u0644 \u0627 \u062a \u0646 \u0645 \u06a9 \u06af|\u0638 \u0637 \u0632 \u0631 \u0630 \u062f \u067e \u0648 \u0698",
            true, false, "fa-IR", dict("2018","fa"), "Persian layout (RTL)"),
        new Lang("ru", "Russian", "\u0420\u0443\u0441\u0441\u043a\u0438\u0439",
            "\u0439 \u0446 \u0443 \u043a \u0435 \u043d \u0433 \u0448 \u0449 \u0437 \u0445 \u044a|\u0444 \u044b \u0432 \u0430 \u043f \u0440 \u043e \u043b \u0434 \u0436 \u044d|\u044f \u0447 \u0441 \u043c \u0438 \u0442 \u044c \u0431 \u044e",
            false, false, "ru-RU", dict("2018","ru"), "Cyrillic layout"),
        new Lang("uk", "Ukrainian", "\u0423\u043a\u0440\u0430\u0457\u043d\u0441\u044c\u043a\u0430",
            "\u0439 \u0446 \u0443 \u043a \u0435 \u043d \u0433 \u0448 \u0449 \u0437 \u0445 \u0457|\u0444 \u0456 \u0432 \u0430 \u043f \u0440 \u043e \u043b \u0434 \u0436 \u0454|\u044f \u0447 \u0441 \u043c \u0438 \u0442 \u044c \u0431 \u044e",
            false, false, "uk-UA", dict("2018","uk"), "Cyrillic layout"),
        new Lang("el", "Greek", "\u0395\u03bb\u03bb\u03b7\u03bd\u03b9\u03ba\u03ac",
            "\u03c2 \u03b5 \u03c1 \u03c4 \u03c5 \u03b8 \u03b9 \u03bf \u03c0|\u03b1 \u03c3 \u03b4 \u03c6 \u03b3 \u03b7 \u03be \u03ba \u03bb|\u03b6 \u03c7 \u03c8 \u03c9 \u03b2 \u03bd \u03bc",
            false, false, "el-GR", dict("2018","el"), "Greek layout"),
        new Lang("he", "Hebrew", "\u05e2\u05d1\u05e8\u05d9\u05ea",
            "\u05e7 \u05e8 \u05d0 \u05d8 \u05d5 \u05df \u05dd \u05e4|\u05e9 \u05d3 \u05d2 \u05db \u05e2 \u05d9 \u05d7 \u05dc \u05da \u05e3|\u05d6 \u05e1 \u05d1 \u05d4 \u05e0 \u05de \u05e6 \u05ea \u05e5",
            true, false, "he-IL", dict("2018","he"), "Hebrew layout (RTL)"),
        new Lang("tr", "Turkish", "T\u00fcrk\u00e7e",
            "q w e r t y u \u0131 o p \u011f \u00fc|a s d f g h j k l \u015f i|\u00e7 z x c v b n m \u00f6",
            false, true, "tr-TR", dict("2018","tr"), "Turkish Q layout"),
        new Lang("de", "German", "Deutsch",
            "q w e r t z u i o p \u00fc|a s d f g h j k l \u00f6 \u00e4|y x c v b n m \u00df",
            false, true, "de-DE", dict("2018","de"), "QWERTZ layout"),
        new Lang("fr", "French", "Fran\u00e7ais",
            "a z e r t y u i o p|q s d f g h j k l m|w x c v b n \u00e9 \u00e8 \u00e7",
            false, true, "fr-FR", dict("2018","fr"), "AZERTY layout"),
        new Lang("es", "Spanish", "Espa\u00f1ol",
            "q w e r t y u i o p|a s d f g h j k l \u00f1|z x c v b n m \u00e1 \u00e9 \u00ed \u00f3 \u00fa",
            false, true, "es-ES", dict("2018","es"), "Spanish layout"),
        new Lang("pt", "Portuguese", "Portugu\u00eas",
            "q w e r t y u i o p|a s d f g h j k l \u00e7|z x c v b n m \u00e3 \u00f5 \u00e1 \u00e9",
            false, true, "pt-PT", dict("2018","pt"), "Portuguese layout"),
        new Lang("it", "Italian", "Italiano",
            "q w e r t y u i o p|a s d f g h j k l \u00f2 \u00e0|z x c v b n m \u00e8 \u00ec \u00f9",
            false, true, "it-IT", dict("2018","it"), "Italian layout"),
        new Lang("nl", "Dutch", "Nederlands", QWERTY, null, false, true, "nl-NL", dict("2018","nl"), "QWERTY layout"),
        new Lang("pl", "Polish", "Polski",
            "q w e r t y u i o p|a s d f g h j k l \u0142|z x c v b n m \u0105 \u0107 \u0119 \u0144 \u00f3 \u015b \u017a \u017c",
            false, true, "pl-PL", dict("2018","pl"), "Polish layout"),
        new Lang("id", "Indonesian", "Bahasa Indonesia", QWERTY, null, false, true, "id-ID", dict("2018","id"), "QWERTY layout"),
        new Lang("ms", "Malay", "Bahasa Melayu", QWERTY, null, false, true, "ms-MY", dict("2018","ms"), "QWERTY layout"),
        new Lang("vi", "Vietnamese", "Ti\u1ebfng Vi\u1ec7t",
            "q w e r t y u i o p|a s d f g h j k l \u0111|z x c v b n m \u0103 \u00e2 \u00ea \u00f4 \u01a1 \u01b0",
            "q w e r t y u i o p|a s d f g h j k l \u0110|z x c v b n m \u0300 \u0301 \u0309 \u0303 \u0323",
            false, true, "vi-VN", dict("2018","vi"), "Shift = tone marks"),
        new Lang("th", "Thai", "\u0e44\u0e17\u0e22",
            "\u0e46 \u0e44 \u0e33 \u0e1e \u0e30 \u0e31 \u0e35 \u0e23 \u0e19 \u0e22 \u0e1a \u0e25|\u0e1f \u0e2b \u0e01 \u0e14 \u0e40 \u0e49 \u0e48 \u0e32 \u0e2a \u0e27 \u0e07|\u0e1c \u0e1b \u0e41 \u0e2d \u0e34 \u0e37 \u0e17 \u0e21 \u0e43 \u0e1d",
            "\u0e45 \u0e24 \u0e20 \u0e16 \u0e38 \u0e39 \u0e36 \u0e47 \u0e19 \u0e2f \u0e0d \u0e10|\u0e09 \u0e2e \u0e0f \u0e0e \u0e18 \u0e4b \u0e4a \u0e29 \u0e28 \u0e0b \u0e2c|\u0e03 \u0e2c \u0e03 \u0e2e \u0e34 \u0e37 \u0e12 \u0e26 \u0e0c \u0e0d",
            false, false, "th-TH", dict("2018","th"), "Kedmanee layout"),
        new Lang("ko", "Korean", "\ud55c\uad6d\uc5b4",
            "\u3142 \u3148 \u3137 \u3131 \u3145 \u315b \u3155 \u3151 \u3150 \u3154|\u3141 \u3134 \u3147 \u3139 \u314e \u3157 \u3153 \u314f \u3163|\u314b \u314c \u314a \u314d \u3160 \u315c \u3161",
            "\u3143 \u3149 \u3138 \u3132 \u3146 \u315b \u3155 \u3152 \u3156 \u3154|\u3141 \u3134 \u3147 \u3139 \u314e \u3157 \u3153 \u314f \u3163|\u314b \u314c \u314a \u314d \u3160 \u315c \u3161",
            false, false, "ko-KR", dict("2018","ko"), "2-beolsik \u00b7 jamo combine into syllables"),
        new Lang("ja", "Japanese", "\u65e5\u672c\u8a9e",
            "\u3042 \u304b \u3055 \u305f \u306a \u306f \u307e \u3084 \u3089 \u308f|\u3044 \u304d \u3057 \u3061 \u306b \u3072 \u307f \u308a \u3093|\u3046 \u304f \u3059 \u3064 \u306c \u3075 \u3080 \u3086 \u308b \u3092|\u3048 \u3051 \u305b \u3066 \u306d \u3078 \u3081 \u308c \u30fc|\u304a \u3053 \u305d \u3068 \u306e \u307b \u3082 \u3088 \u308d",
            "\u3041 \u304c \u3056 \u3060 \u306a \u3070 \u307e \u3083 \u3089 \u308f|\u3043 \u304e \u3058 \u3062 \u306b \u3073 \u307f \u308a \u3093|\u3045 \u3050 \u305a \u3065 \u306c \u3076 \u3080 \u3085 \u308b \u3092|\u3047 \u3052 \u305c \u3067 \u306d \u3079 \u3081 \u308c \u30fc|\u3049 \u3054 \u305e \u3069 \u306e \u307d \u3082 \u3088 \u308d",
            false, false, "ja-JP", null, "Hiragana layout \u00b7 Shift = dakuten/small kana"),
        new Lang("zh", "Chinese (Pinyin)", "\u4e2d\u6587",
            QWERTY, null, false, true, "zh-CN", null, "Pinyin composing \u00b7 tap candidate for \u6c49\u5b57"),
        new Lang("sv", "Swedish", "Svenska",
            "q w e r t y u i o p \u00e5|a s d f g h j k l \u00f6 \u00e4|z x c v b n m",
            false, true, "sv-SE", dict("2018","sv"), "Swedish layout"),
        new Lang("da", "Danish", "Dansk",
            "q w e r t y u i o p \u00e5|a s d f g h j k l \u00e6 \u00f8|z x c v b n m",
            false, true, "da-DK", dict("2018","da"), "Danish layout"),
        new Lang("fi", "Finnish", "Suomi",
            "q w e r t y u i o p \u00e5|a s d f g h j k l \u00f6 \u00e4|z x c v b n m",
            false, true, "fi-FI", dict("2018","fi"), "Finnish layout"),
        new Lang("cs", "Czech", "\u010ce\u0161tina",
            "q w e r t z u i o p|a s d f g h j k l \u016f|y x c v b n m \u011b \u0161 \u010d \u0159 \u017e \u00fd \u00e1 \u00ed \u00e9",
            false, true, "cs-CZ", dict("2018","cs"), "Czech layout"),
        new Lang("hu", "Hungarian", "Magyar",
            "q w e r t z u i o p \u0151 \u00fa|a s d f g h j k l \u00e9 \u00e1|y x c v b n m \u00f6 \u00fc \u00f3 \u0171",
            false, true, "hu-HU", dict("2018","hu"), "Hungarian layout"),
        new Lang("ro", "Romanian", "Rom\u00e2n\u0103",
            "q w e r t z u i o p \u0103 \u00ee|a s d f g h j k l \u0219 \u021b|y x c v b n m \u00e2",
            false, true, "ro-RO", dict("2018","ro"), "Romanian layout"),
        new Lang("bg", "Bulgarian", "\u0411\u044a\u043b\u0433\u0430\u0440\u0441\u043a\u0438",
            "\u044f \u0432 \u0435 \u0440 \u0442 \u044a \u0443 \u0438 \u043e \u043f \u0448 \u0449|\u0430 \u0441 \u0434 \u0444 \u0433 \u0445 \u0439 \u043a \u043b \u0436 \u0447|\u0437 \u044c \u0446 \u0436 \u0431 \u043d \u043c \u044e",
            false, false, "bg-BG", dict("2018","bg"), "Cyrillic layout"),
        new Lang("sr", "Serbian", "\u0421\u0440\u043f\u0441\u043a\u0438",
            "\u0459 \u045a \u0435 \u0440 \u0442 \u0437 \u0443 \u0438 \u043e \u043f \u0448 \u0452|\u0430 \u0441 \u0434 \u0444 \u0433 \u0445 \u0458 \u043a \u043b \u0447 \u045b|\u0437 \u044f \u0446 \u0432 \u0431 \u043d \u043c \u0436",
            false, false, "sr-RS", null, "Cyrillic layout \u00b7 no dictionary pack"),
        new Lang("ka", "Georgian", "\u10e5\u10d0\u10e0\u10d7\u10e3\u10da\u10d8",
            "\u10e5 \u10ec \u10d4 \u10e0 \u10e2 \u10e2 \u10e3 \u10d8 \u10dd \u10de|\u10d0 \u10e1 \u10d3 \u10e4 \u10d2 \u10f0 \u10ef \u10d9 \u10da \u10e8|\u10d6 \u10e6 \u10ea \u10d5 \u10d1 \u10dc \u10db \u10e9 \u10e0",
            false, false, "ka-GE", null, "Georgian layout \u00b7 no dictionary pack"),
        new Lang("hy", "Armenian", "\u0540\u0561\u0575\u0565\u0580\u0565\u0576",
            "\u0584 \u0578 \u0565 \u0580 \u057f \u0568 \u0578\u0582 \u056b \u0585 \u057a \u056d \u056e|\u0561 \u057d \u0564 \u0586 \u0563 \u0570 \u0575 \u056f \u056c \u0577|\u0566 \u0572 \u0581 \u057e \u0562 \u0576 \u0574 \u0576",
            false, false, "hy-AM", null, "Armenian layout \u00b7 no dictionary pack"),
        new Lang("ne", "Nepali", "\u0928\u0947\u092a\u093e\u0932\u0940",
            "\u0926 \u0924 \u0939 \u0928 \u092c \u092e \u0905 \u0907 \u0913 \u092a|\u0930 \u0915 \u0938 \u0932 \u0917 \u092c \u093e \u093f \u0941 \u0942|\u0936 \u0927 \u0925 \u0920 \u092d \u0923 \u0947 \u094b \u094d \u0901",
            false, false, "ne-NP", null, "Devanagari layout \u00b7 no dictionary pack"),
        new Lang("ta", "Tamil", "\u0ba4\u0bae\u0bbf\u0bb4\u0bcd",
            "\u0b85 \u0b86 \u0b87 \u0b88 \u0b89 \u0b8a \u0b8e \u0b8f \u0b90 \u0b92|\u0b95 \u0b99 \u0b9a \u0b9e \u0b9f \u0ba3 \u0ba4 \u0ba8 \u0baa \u0bae|\u0baf \u0bb0 \u0bb2 \u0bb5 \u0bb4 \u0bb3 \u0bb1 \u0ba9|\u0bbe \u0bbf \u0bc1 \u0bc2 \u0bc6 \u0bc7 \u0bc8 \u0bca \u0bcb \u0bcc \u0bcd",
            false, false, "ta-IN", null, "Tamil layout \u00b7 no dictionary pack"),
        new Lang("te", "Telugu", "\u0c24\u0c46\u0c32\u0c41\u0c17\u0c41",
            "\u0c05 \u0c06 \u0c07 \u0c08 \u0c09 \u0c0a \u0c0e \u0c0f \u0c10 \u0c12|\u0c15 \u0c16 \u0c17 \u0c18 \u0c19 \u0c1a \u0c1b \u0c1c \u0c1d \u0c1e|\u0c1f \u0c20 \u0c21 \u0c22 \u0c23 \u0c24 \u0c25 \u0c26 \u0c27 \u0c28|\u0c2a \u0c2b \u0c2c \u0c2d \u0c2e \u0c2f \u0c30 \u0c32 \u0c35|\u0c36 \u0c37 \u0c38 \u0c39 \u0c3e \u0c3f \u0c40 \u0c41 \u0c42 \u0c46 \u0c47 \u0c48 \u0c4a \u0c4b \u0c4c \u0c4d",
            false, false, "te-IN", null, "Telugu layout \u00b7 no dictionary pack"),
        new Lang("sw", "Swahili", "Kiswahili", QWERTY, null, false, true, "sw-KE", null, "QWERTY layout \u00b7 no dictionary pack"),
        new Lang("az", "Azerbaijani", "Az\u0259rbaycan",
            "q w e r t y u i o p \u011f \u00fc|a s d f g h j k l \u015f \u0131|\u00e7 z x c v b n m \u00f6 \u0259",
            false, true, "az-AZ", null, "Azerbaijani layout \u00b7 no dictionary pack"),
        new Lang("kk", "Kazakh", "\u049a\u0430\u0437\u0430\u049b\u0448\u0430",
            "\u0439 \u0446 \u0443 \u043a \u0435 \u043d \u0433 \u0448 \u0449 \u0437 \u0445 \u044a|\u0444 \u044b \u0432 \u0430 \u043f \u0440 \u043e \u043b \u0434 \u0436 \u044d|\u044f \u0447 \u0441 \u043c \u0438 \u0442 \u044c \u0431 \u044e \u04d9 \u0493 \u049b \u04a3 \u04e9 \u04b1 \u04af \u04bb \u0456",
            false, false, "kk-KZ", null, "Cyrillic layout \u00b7 no dictionary pack"),
    };

    public static Lang byCode(String code) {
        if (code != null) for (Lang l : ALL) if (l.code.equals(code)) return l;
        return ALL[0];
    }

    // ---- enabled / current persistence ----
    public static List<String> enabled(SharedPreferences p) {
        String raw = p.getString("enabledLangs", null);
        List<String> out = new ArrayList<>();
        if (raw == null) {
            // migrate legacy English/Bangla toggles; defaults both ON
            if (p.getBoolean("langEnglish", true)) out.add("en");
            if (p.getBoolean("langBangla", true)) out.add("bn-avro");
            if (out.isEmpty()) out.add("en");
            return out;
        }
        for (String c : raw.split(",")) {
            c = c.trim();
            if (!c.isEmpty() && byCode(c).code.equals(c) && !out.contains(c)) out.add(c);
        }
        if (out.isEmpty()) out.add("en");
        return out;
    }
    public static void saveEnabled(SharedPreferences p, List<String> codes) {
        if (codes.isEmpty()) codes = new ArrayList<>(Arrays.asList("en"));
        p.edit().putString("enabledLangs", String.join(",", codes))
                .putBoolean("langEnglish", codes.contains("en"))
                .putBoolean("langBangla", codes.contains("bn-avro"))
                .apply();
    }
    public static String current(SharedPreferences p) {
        String cur = p.getString("currentLang", "en");
        List<String> en = enabled(p);
        return en.contains(cur) ? cur : en.get(0);
    }
    public static void setCurrent(SharedPreferences p, String code) {
        p.edit().putString("currentLang", code).apply();
    }

    // ---- downloaded dictionary packs ----
    public static File dictFile(Context c, String code) {
        return new File(c.getFilesDir(), "dict_" + code + ".txt");
    }
    public static boolean dictDownloaded(Context c, String code) {
        File f = dictFile(c, code);
        return f.exists() && f.length() > 100;
    }
    /** Download a frequency wordlist, keep top 4000 words. Blocking: call off UI thread. */
    public static boolean downloadDict(Context c, Lang lang) {
        if (lang.dictUrl == null) return false;
        try {
            java.net.HttpURLConnection conn =
                    (java.net.HttpURLConnection) new java.net.URL(lang.dictUrl).openConnection();
            conn.setConnectTimeout(15000); conn.setReadTimeout(30000);
            conn.setRequestProperty("User-Agent", "Samiboard/2.1.5");
            if (conn.getResponseCode() != 200) return false;
            BufferedReader br = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), "UTF-8"));
            File tmp = new File(c.getFilesDir(), "dict_" + lang.code + ".tmp");
            BufferedWriter bw = new BufferedWriter(
                    new OutputStreamWriter(new FileOutputStream(tmp), "UTF-8"));
            String line; int n = 0;
            while ((line = br.readLine()) != null && n < 4000) {
                String w = line.trim().split("\\s+")[0];
                if (w.length() >= 2 && w.length() <= 30) { bw.write(w); bw.newLine(); n++; }
            }
            br.close(); bw.close(); conn.disconnect();
            if (n < 50) { tmp.delete(); return false; }
            File dest = dictFile(c, lang.code);
            if (dest.exists()) dest.delete();
            return tmp.renameTo(dest);
        } catch (Exception e) {
            return false;
        }
    }
    private static String cachedDictCode = null;
    private static List<String> cachedDictWords = null;
    public static List<String> dictWords(Context c, String code) {
        if (code.equals(cachedDictCode) && cachedDictWords != null) return cachedDictWords;
        List<String> out = new ArrayList<>();
        try {
            BufferedReader br = new BufferedReader(new InputStreamReader(
                    new FileInputStream(dictFile(c, code)), "UTF-8"));
            String line;
            while ((line = br.readLine()) != null) if (!line.trim().isEmpty()) out.add(line.trim());
            br.close();
        } catch (Exception e) {}
        cachedDictCode = code; cachedDictWords = out;
        return out;
    }
    public static void clearDictCache() { cachedDictCode = null; cachedDictWords = null; }

    // ---- Basic Pinyin candidates (common syllables) ----
    private static final Map<String, String[]> PINYIN = new HashMap<>();
    static {
        String[][] data = {
            {"wo","\u6211 \u5367 \u63e1"},{"ni","\u4f60 \u59ae \u6ce5"},{"ta","\u4ed6 \u5979 \u5b83 \u5854"},
            {"hao","\u597d \u53f7 \u8017"},{"ma","\u5417 \u5988 \u9a6c \u7801"},{"men","\u4eec \u95e8"},
            {"de","\u7684 \u5f97 \u5fb7"},{"le","\u4e86 \u4e50"},{"shi","\u662f \u65f6 \u4e8b \u5341 \u5e02"},
            {"bu","\u4e0d \u90e8 \u6b65"},{"zai","\u5728 \u518d"},{"you","\u6709 \u53c8 \u53cb \u6cb9"},
            {"ren","\u4eba \u8ba4"},{"da","\u5927 \u6253 \u8fbe"},{"xiao","\u5c0f \u7b11 \u6821"},
            {"zhong","\u4e2d \u79cd \u91cd"},{"guo","\u56fd \u8fc7 \u679c"},{"tian","\u5929 \u7530 \u751c"},
            {"jin","\u4eca \u91d1 \u8fdb \u8fd1"},{"ming","\u660e \u540d \u547d"},{"ri","\u65e5"},
            {"yue","\u6708 \u8d8a \u60a6"},{"nian","\u5e74 \u5ff5"},{"shui","\u6c34 \u8c01 \u7761"},
            {"chi","\u5403 \u8f9f \u6c60"},{"he","\u548c \u559d \u5408 \u6cb3"},{"qu","\u53bb \u53d6 \u8da3"},
            {"lai","\u6765"},{"kan","\u770b \u780d"},{"ting","\u542c \u5ead"},{"shuo","\u8bf4"},
            {"xiang","\u60f3 \u5411 \u50cf \u9999"},{"ai","\u7231 \u6328"},{"xie","\u8c22 \u5199 \u978b"},
            {"qing","\u8bf7 \u9752 \u60c5"},{"wen","\u95ee \u6587 \u95fb"},{"peng","\u670b \u78b0"},
            {"jia","\u5bb6 \u52a0 \u4ef7 \u5047"},{"xue","\u5b66 \u96ea \u8840"},{"sheng","\u751f \u58f0 \u7701"},
            {"lao","\u8001 \u52b3"},{"shi2","\u5e08"},{"gong","\u5de5 \u516c \u529f"},
            {"zuo","\u4f5c \u5750 \u5de6 \u505a"},{"qian","\u94b1 \u524d \u5343"},{"mai","\u4e70 \u5356"},
            {"che","\u8f66"},{"lu","\u8def \u5f55 \u9646"},{"dian","\u7535 \u5e97 \u70b9"},
            {"hua","\u8bdd \u82b1 \u753b \u5316"},{"shu","\u4e66 \u6811 \u6570 \u8f93"},
            {"zi","\u5b57 \u81ea \u5b50"},{"han","\u6c49 \u6c57"},{"yu","\u8bed \u96e8 \u9c7c \u7389"},
            {"ying","\u82f1 \u5e94 \u8425"},{"wen2","\u6587"},{"mei","\u7f8e \u6ca1 \u59b9 \u6885"},
            {"kai","\u5f00"},{"guan","\u5173 \u7ba1 \u9986"},{"xin","\u65b0 \u5fc3 \u4fe1"},
            {"jiu","\u65e7 \u4e5d \u5c31 \u9152"},{"duo","\u591a \u593a"},{"shao","\u5c11"},
            {"kuai","\u5feb \u5757 \u7b77"},{"man","\u6162 \u6ee1"},{"gao","\u9ad8 \u544a \u7cd5"},
            {"di","\u4f4e \u5730 \u7b2c \u5e1d"},{"chang","\u957f \u5e38 \u573a \u5382"},
            {"duan","\u77ed \u6bb5 \u65ad"},{"re","\u70ed"},{"leng","\u51b7"},
            {"zao","\u65e9 \u9020"},{"wan","\u665a \u4e07 \u7897 \u73a9"},{"ye","\u591c \u4e5f \u53f6"},
            {"shang","\u4e0a \u5546 \u4f24"},{"xia","\u4e0b \u590f \u867e"},{"qian2","\u524d"},
            {"hou","\u540e \u5019"},{"zuo2","\u5de6"},{"you2","\u53f3"},
            {"dong","\u4e1c \u52a8 \u51ac"},{"xi","\u897f \u559c \u5e0c \u6d17 \u7cfb"},
            {"nan","\u5357 \u7537 \u96be"},{"bei","\u5317 \u88ab \u676f \u5907"},
            {"jing","\u4eac \u7cbe \u666f \u9759"},{"hai","\u6d77 \u8fd8 \u5bb3"},
            {"shan","\u5c71 \u5584 \u886b"},{"chuan","\u5ddd \u7a7f \u8239 \u4f20"},
            {"men2","\u95e8"},{"kou","\u53e3"},{"shou","\u624b \u9996 \u5b88"},
            {"zu","\u8db3 \u65cf \u79df"},{"yan","\u773c \u8a00 \u70df \u5ca9"},
            {"er","\u8033 \u4e8c \u800c \u513f"},{"bi","\u9f3b \u7b14 \u6bd4 \u5fc5"},
            {"tou","\u5934 \u6295 \u900f"},{"xin2","\u5fc3"},{"li","\u529b \u91cc \u7406 \u793c \u674e"},
            {"qi","\u6c14 \u4e03 \u8d77 \u5947 \u5668"},{"feng","\u98ce \u4e30 \u5cf0"},
            {"yu2","\u96e8"},{"xue2","\u96ea"},{"yun","\u4e91 \u8fd0"},
            {"xing","\u661f \u884c \u6027 \u59d3"},{"guang","\u5149 \u5e7f"},
            {"an","\u5b89 \u6309 \u6697"},{"ping","\u5e73 \u74f6 \u8bc4"},
            {"le2","\u4e50"},{"xi2","\u559c"},{"huan","\u6b22 \u6362 \u73af"},
            {"ying2","\u8fce"},{"song","\u9001 \u5b8b \u677e"},{"jie","\u63a5 \u59d0 \u8857 \u8282 \u89e3"},
            {"bang","\u5e2e \u68d2"},{"zhu","\u4f4f \u4e3b \u6ce8 \u732a \u7af9"},
            {"zhao","\u627e \u7167 \u8d75"},{"dao","\u5230 \u9053 \u5c9b \u5200"},
            {"gei","\u7ed9"},{"rang","\u8ba9 \u58e4"},{"ba","\u628a \u7238 \u5427 \u516b"},
            {"bei2","\u88ab"},{"cong","\u4ece \u806a"},{"xiang2","\u5411"},
            {"dui","\u5bf9 \u961f"},{"gen","\u8ddf \u6839"},{"he2","\u548c"},
            {"huo","\u548c \u706b \u6216 \u8d27 \u6d3b"},{"dan","\u4f46 \u5355 \u5f39 \u86cb"},
            {"yin","\u56e0 \u97f3 \u94f6 \u5370"},{"wei","\u4e3a \u4f4d \u672a \u5473 \u536b"},
            {"suo","\u6240 \u7d22 \u9501"},{"yi","\u4e00 \u4e5f \u610f \u6613 \u8863 \u533b"},
            {"er2","\u800c"},{"qie","\u4e14 \u5207"},{"ru","\u5982 \u5165 \u4e73"},
            {"guo2","\u679c"},{"ran","\u7136 \u67d3"},{"zhe","\u8fd9 \u7740 \u6298 \u54f2"},
            {"na","\u90a3 \u54ea \u62ff"},{"zhe2","\u8fd9"},{"mei2","\u6ca1"},
            {"shen","\u4ec0 \u8eab \u6df1 \u795e \u7533"},{"me","\u4e48"},
            {"zen","\u600e"},{"yang","\u6837 \u9633 \u6d0b \u517b"},
            {"ji","\u51e0 \u673a \u8bb0 \u7ea7 \u6025 \u96c6"},{"dian2","\u70b9"},
            {"xie2","\u4e9b"},{"ge","\u4e2a \u6b4c \u54e5 \u9694 \u683c"},
            {"wei2","\u4f4d"},{"ci","\u6b21 \u8bcd \u78c1 \u523a"},
            {"hui","\u4f1a \u56de \u7070 \u6325"},{"pian","\u7247 \u504f \u9a97"},
            {"ke","\u53ef \u79d1 \u8bfe \u5ba2 \u523b"},{"neng","\u80fd"},
            {"ying3","\u5e94"},{"gai","\u8be5 \u6539 \u76d6"},{"yao","\u8981 \u836f \u6447 \u8170"},
            {"yuan","\u613f \u5143 \u5706 \u56ed \u8fdc \u539f"},{"gan","\u6562 \u5e72 \u611f \u6746"},
            {"ken","\u80af \u57a6"},{"xu","\u8bb8 \u9700 \u5f90 \u5e8f"},
            {"bi2","\u5fc5"},{"xu2","\u987b"},{"de2","\u5f97"},
        };
        for (String[] d : data) PINYIN.put(d[0].replaceAll("[0-9]", ""), d[1].split(" "));
    }
    public static String[] pinyinCandidates(String pinyin) {
        String[] c = PINYIN.get(pinyin.toLowerCase(Locale.ROOT));
        return c == null ? new String[0] : c;
    }
}
