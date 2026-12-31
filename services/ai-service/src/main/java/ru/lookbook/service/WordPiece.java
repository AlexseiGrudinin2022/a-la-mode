package ru.lookbook.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Токенизатор словаря RuBERT. Сохраняет регистр и разбивает слова на самые длинные известные части.
 */
final class WordPiece {
  private static final Pattern TOKENS = Pattern.compile("[\\p{L}\\p{M}\\p{N}]+|[^\\s\\p{Z}]");
  private static final int MAX_TOKENS = 64;
  private final Map<String, Integer> dictionary = new HashMap<>();

  WordPiece(final List<String> vocabulary) {
    for (int i = 0; i < vocabulary.size(); i++) {
      dictionary.put(vocabulary.get(i), i);
    }
  }

  List<Integer> encode(final String text) {
    final var ids = new ArrayList<Integer>();
    ids.add(dictionary.get("[CLS]"));
    final var tokens = TOKENS.matcher(text);
    while (ids.size() < MAX_TOKENS - 1 && tokens.find()) {
      final var pieces = pieces(tokens.group());
      ids.addAll(pieces.subList(0, Math.min(MAX_TOKENS - ids.size() - 1, pieces.size())));
    }
    ids.add(dictionary.get("[SEP]"));
    return ids;
  }

  private List<Integer> pieces(final String word) {
    final var parts = new ArrayList<Integer>();
    int start = 0;
    while (start < word.length()) {
      int end = word.length();
      Integer piece = null;
      while (end > start) {
        piece = dictionary.get((start == 0 ? "" : "##") + word.substring(start, end));
        if (piece != null) {
          break;
        }
        end--;
      }
      if (piece == null) {
        return List.of(dictionary.get("[UNK]"));
      }
      parts.add(piece);
      start = end;
    }
    return parts;
  }
}
