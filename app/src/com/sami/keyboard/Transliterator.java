package com.sami.keyboard;

/** Avro-style phonetic English -> Bangla transliteration (original implementation). */
public class Transliterator {
    private static final String[][] CONS = {
        {"kkh","\u0995\u09cd\u09b7"}, {"kh","\u0996"}, {"gh","\u0998"}, {"Ng","\u0999"},
        {"ch","\u099b"}, {"jh","\u099d"}, {"Th","\u09a0"}, {"Dh","\u09a2"}, {"th","\u09a5"},
        {"dh","\u09a7"}, {"ph","\u09ab"}, {"bh","\u09ad"}, {"sh","\u09b6"}, {"Sh","\u09b7"},
        {"Rh","\u09dd"}, {"k","\u0995"}, {"g","\u0997"}, {"c","\u099a"}, {"C","\u099a"},
        {"j","\u099c"}, {"T","\u099f"}, {"D","\u09a1"}, {"N","\u09a3"}, {"t","\u09a4"},
        {"d","\u09a6"}, {"n","\u09a8"}, {"p","\u09aa"}, {"f","\u09ab"}, {"b","\u09ac"},
        {"v","\u09ad"}, {"m","\u09ae"}, {"z","\u09af"}, {"r","\u09b0"}, {"l","\u09b2"},
        {"s","\u09b8"}, {"h","\u09b9"}, {"R","\u09dc"}, {"q","\u0995"}, {"G","\u0997"},
        {"J","\u099c"}, {"P","\u09aa"}, {"B","\u09ac"}, {"M","\u09ae"}, {"L","\u09b2"},
        {"S","\u09b8"}, {"H","\u09b9"}, {"K","\u0995"}, {"F","\u09ab"}, {"V","\u09ad"}
    };

    public static String convert(String in) {
        StringBuilder out = new StringBuilder();
        boolean prevCons = false; boolean prevY = false; boolean prevR = false;
        int i = 0, n = in.length();
        while (i < n) {
            String rest = in.substring(i);
            char ch = in.charAt(i);
            if (rest.startsWith("t``")) { out.append('\u09ce'); i += 3; prevCons = false; continue; }
            // ng -> anusvara
            if (rest.startsWith("ng") && !rest.startsWith("ngg")) {
                out.append('\u0982'); i += 2; prevCons = false; continue;
            }
            // vowel digraphs / rri
            String vow = null; int vlen = 0;
            if (rest.startsWith("oi")) { vow = "oi"; vlen = 2; }
            else if (rest.startsWith("ou")) { vow = "ou"; vlen = 2; }
            else if (rest.startsWith("rri")) { vow = "rri"; vlen = 3; }
            else if ("aiIuUeOo".indexOf(ch) >= 0) { vow = String.valueOf(ch); vlen = 1; }
            if (vow != null) {
                boolean atEnd = (i + vlen >= n) || " .,!?;:".indexOf(in.charAt(i+vlen)) >= 0;
                if (prevCons) {
                    switch (vow) {
                        case "a": out.append('\u09be'); break;
                        case "i": out.append('\u09bf'); break;
                        case "I": out.append('\u09c0'); break;
                        case "u": out.append('\u09c1'); break;
                        case "U": out.append('\u09c2'); break;
                        case "e": out.append('\u09c7'); break;
                        case "O": out.append('\u09cb'); break;
                        case "o": if (atEnd && !prevY) out.append('\u09cb'); break; // inherent, or ো at word end
                        case "oi": out.append('\u09c8'); break;
                        case "ou": out.append('\u09cc'); break;
                        case "rri": out.append('\u09c3'); break;
                    }
                } else {
                    switch (vow) {
                        case "a": out.append('\u0986'); break;
                        case "i": out.append('\u0987'); break;
                        case "I": out.append('\u0988'); break;
                        case "u": out.append('\u0989'); break;
                        case "U": out.append('\u098a'); break;
                        case "e": out.append('\u098f'); break;
                        case "O": case "o": out.append(vow.equals("O") ? '\u0993' : '\u0985'); break;
                        case "oi": out.append('\u0990'); break;
                        case "ou": out.append('\u0994'); break;
                        case "rri": out.append('\u098b'); break;
                    }
                }
                i += vlen; prevCons = false; prevY = false; continue;
            }
            // y / w special
            if (ch == 'y' || ch == 'Y') {
                if (prevCons) out.append("\u09cd\u09af");       // য-ফলা
                else out.append('\u09df');                        // য়
                prevY = !prevCons; i++; prevCons = true; continue;
            }
            if (ch == 'w' || ch == 'W') {
                if (prevCons) out.append("\u09cd\u09ac");       // ব-ফলা-ish
                else out.append("\u0993\u09df");
                i++; prevCons = true; continue;
            }
            if (ch == 'x' || ch == 'X') {
                if (prevCons) out.append('\u09cd');
                out.append("\u0995\u09cd\u09b8"); i++; prevCons = true; continue;
            }
            // consonants (longest match first in table order)
            boolean matched = false;
            for (String[] c : CONS) {
                if (rest.startsWith(c[0])) {
                    boolean nextIsVowel = i + c[0].length() < n && "aiIuUeOo".indexOf(in.charAt(i + c[0].length())) >= 0;
                    if (prevCons && !(prevR && nextIsVowel)) { out.append('\u09cd'); out.append(c[1]); }
                    else out.append(c[1]);
                    prevR = c[0].equals("r");
                    i += c[0].length(); prevCons = true; matched = true; break;
                }
            }
            if (matched) continue;
            // punctuation / digits / signs
            if (ch >= '0' && ch <= '9') { out.append((char) ('\u09e6' + (ch - '0'))); prevCons = false; }
            else if (ch == '.') { out.append('\u0964'); prevCons = false; }
            else if (ch == ':') { out.append('\u0983'); prevCons = false; }
            else if (ch == '^') { out.append('\u0981'); prevCons = false; }
            else if (ch == '`') { /* hasant suppressor: nothing */ }
            else { out.append(ch); prevCons = false; }
            i++;
        }
        return out.toString();
    }
}
