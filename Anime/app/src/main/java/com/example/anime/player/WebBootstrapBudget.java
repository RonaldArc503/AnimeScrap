package com.example.anime.player;

/** Only dispatched evaluations consume attempts; a busy JS gate still has a deadline. */
final class WebBootstrapBudget {
    private final int maxAttempts;
    private final long deadline;
    private int attempts;

    WebBootstrapBudget(int maxAttempts, long startedAt) {
        this.maxAttempts = maxAttempts;
        deadline = startedAt + 45_000L;
    }

    boolean canRetry(long now) { return attempts < maxAttempts && now < deadline; }
    void evaluationSent() { attempts++; }
    int attempts() { return attempts; }
}
