package com.example.agent.a13;

/**
 * pass@k 的无偏估计（Chen et al., 2021）：n 次独立采样中 c 次通过，
 * 估计“任取 k 个样本至少有一个通过”的概率：1 - C(n-c,k)/C(n,k)。
 *
 * <p>注意：它与 τ-bench 使用的 pass^k（k 次全部成功的一致性指标）不是同一个东西。</p>
 */
public final class PassAtK {

    private PassAtK() {
    }

    public static double estimate(int n, int c, int k) {
        if (n < 1) {
            throw new IllegalArgumentException("n 必须 >= 1");
        }
        if (c < 0 || c > n) {
            throw new IllegalArgumentException("c 必须在 0..n 之间");
        }
        if (k < 1 || k > n) {
            throw new IllegalArgumentException("k 必须在 1..n 之间");
        }
        if (c == 0) {
            return 0.0;
        }
        if (n - c < k) {
            return 1.0;
        }
        double noPass = 1.0;
        for (int i = 0; i < k; i++) {
            noPass *= (double) (n - c - i) / (n - i);
        }
        return Math.max(0.0, Math.min(1.0, 1.0 - noPass));
    }
}
