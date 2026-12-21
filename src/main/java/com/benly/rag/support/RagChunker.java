package com.benly.rag.support;

import java.util.ArrayList;
import java.util.List;

public final class RagChunker {

    public static final String VERSION = "company-rag-v1";

    private static final int MAX_LENGTH = 800;
    private static final int OVERLAP = 100;

    private RagChunker() {
    }

    public static List<String> split(String content) {
        if (content == null || content.isBlank()) {
            return List.of();
        }

        int[] characters = content.strip().codePoints().toArray();
        List<String> chunks = new ArrayList<>();

        int start = 0;

        while (start < characters.length) {
            int end = Math.min(
                    start + MAX_LENGTH,
                    characters.length
            );

            if (end < characters.length) {
                for (int position = end - 1;
                     position > start + MAX_LENGTH / 2;
                     position--) {
                    if (characters[position] == '\n') {
                        end = position + 1;
                        break;
                    }
                }
            }

            String chunk = new String(
                    characters,
                    start,
                    end - start
            ).strip();

            if (!chunk.isBlank()) {
                chunks.add(chunk);
            }

            if (end == characters.length) {
                break;
            }

            start = Math.max(start + 1, end - OVERLAP);
        }

        return List.copyOf(chunks);
    }
}