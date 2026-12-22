package com.bvs.readercompanion;

import com.bvs.readercompanion.WordDict.Entry;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** The most likely dictionary entry comes first, since the card selects its first sense. */
final class EntryOrder {
    private EntryOrder() {}

    static void sort(Words words, List<Entry> entries) {
        if (entries.size() < 2 || words.isPhrase()) return;
        String word = words.word().replaceFirst("(?i)['’](s|d|m|t|re|ve|ll)$", "");   // I'm is still I, Holmes's is Holmes
        boolean titleCase = Character.isUpperCase(word.codePointAt(0)) && word.codePoints().anyMatch(Character::isLowerCase);
        boolean preferName = titleCase && !startsSentence(words);
        boolean acronym = isAcronym(words, word);
        entries.sort(Comparator.comparingInt(e -> priority(e, word, titleCase, preferName, acronym)));
    }

    private static int priority(Entry entry, String word, boolean titleCase, boolean preferName, boolean acronym) {
        String headword = entry.headword;
        if (headword.contains(" ")) return headword.toLowerCase(Locale.ROOT).matches("(a|an|the) \\S+") ? 3 : 0;
        if (acronym) return headword.equals(word) ? 1 : 2;
        // Some names have no tag at all: their capital letter tells, unless the word is written like that anyway (I, TV).
        // At the start of a sentence the capital proves nothing, and a tagged one (Polish, adjective) keeps its place.
        boolean untagged = entry.senses.stream().allMatch(s -> s.pos.isEmpty());
        boolean name = entry.senses.stream().allMatch(s -> "proper_noun".equals(s.pos))
                || headword.codePoints().anyMatch(Character::isUpperCase) && (preferName || titleCase && untagged || !headword.equals(word));
        return name == preferName ? 1 : 2;
    }

    /** US or IT among words in lower case; next to another word in capitals they prove nothing (“GIVE US TIME!” he said). */
    private static boolean isAcronym(Words words, String word) {
        if (!allCaps(word)) return false;
        int[] sentence = words.sentence();
        String rest = words.text.substring(sentence[0], words.start) + words.text.substring(words.end, sentence[1]);
        return !allCaps(neighbor(words, -1)) && !allCaps(neighbor(words, 1)) && rest.codePoints().anyMatch(Character::isLowerCase);
    }

    /** The whole word (IT'S, post-WWII) before or after this one; empty if a punctuation mark is between them (the US, UK and France). */
    private static String neighbor(Words words, int step) {
        String text = words.text;
        int edge = step < 0 ? words.start - 1 : words.end, i = edge;
        while (i >= 0 && i < text.length() && Character.isWhitespace(text.charAt(i))) i += step;
        if (i == edge || i < 0 || i >= text.length()) return "";
        Words found = Words.at(text, i);
        return found == null || i < found.start || i >= found.end ? "" : found.word();
    }

    /** Two letters or more: I and A are written like that anyway. */
    private static boolean allCaps(String word) {
        return word.codePoints().filter(Character::isLetter).count() > 1 && word.codePoints().noneMatch(Character::isLowerCase);
    }

    private static boolean startsSentence(Words words) {
        int i = words.start - 1;
        while (i >= 0 && Character.isWhitespace(words.text.charAt(i))) i--;
        // A quotation or a new utterance can start within the surrounding sentence. A straight quote opens only next to the word.
        if (i < 0 || (i == words.start - 1 ? "\"'“‘«([{—–-" : "“‘«([{—–-").indexOf(words.text.charAt(i)) >= 0) return true;
        return words.text.substring(words.sentence()[0], words.start).codePoints().noneMatch(Character::isLetterOrDigit);
    }
}
