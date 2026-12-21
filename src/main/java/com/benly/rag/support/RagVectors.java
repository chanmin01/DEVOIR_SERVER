package com.benly.rag.support;

import com.benly.global.exception.BusinessException;

import static com.benly.rag.exception.RagErrorCode.INDEX_CORRUPTED;

public final class RagVectors {

    private RagVectors() {
    }

    public static void requireValid(
            double[] vector,
            int dimensions
    ) {
        if (vector == null || vector.length != dimensions) {
            throw new BusinessException(INDEX_CORRUPTED);
        }

        double norm = 0;

        for (double value : vector) {
            if (!Double.isFinite(value)) {
                throw new BusinessException(INDEX_CORRUPTED);
            }

            norm += value * value;
        }

        if (!Double.isFinite(norm) || norm <= 0) {
            throw new BusinessException(INDEX_CORRUPTED);
        }
    }

    public static double cosine(
            double[] left,
            double[] right
    ) {
        requireValid(
                left,
                left == null ? 0 : left.length
        );

        requireValid(right, left.length);

        double dot = 0;
        double leftNorm = 0;
        double rightNorm = 0;

        for (int index = 0; index < left.length; index++) {
            dot += left[index] * right[index];
            leftNorm += left[index] * left[index];
            rightNorm += right[index] * right[index];
        }

        double score = dot / Math.sqrt(leftNorm * rightNorm);

        if (!Double.isFinite(score)) {
            throw new BusinessException(INDEX_CORRUPTED);
        }

        return Math.max(-1.0, Math.min(1.0, score));
    }
}