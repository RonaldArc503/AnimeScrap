package com.example.anime.network;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.FutureTask;
import okhttp3.Call;
import okhttp3.Response;

/** Cancels only the HTTP calls owned by this worker, including response body reads. */
public final class CancelableNetworkTask extends FutureTask<Void> {
    private static final ThreadLocal<Scope> CURRENT = new ThreadLocal<>();
    private final Scope scope;

    public CancelableNetworkTask(Runnable work) { this(new Scope(), work); }

    private CancelableNetworkTask(Scope scope, Runnable work) {
        super(() -> {
            Scope previous = CURRENT.get();
            CURRENT.set(scope);
            try {
                if (!scope.isCanceled()) work.run();
            } finally {
                scope.cancel();
                if (previous == null) CURRENT.remove();
                else CURRENT.set(previous);
            }
        }, null);
        this.scope = scope;
    }

    @Override public boolean cancel(boolean mayInterruptIfRunning) {
        scope.cancel();
        return super.cancel(mayInterruptIfRunning);
    }

    static boolean isActive() { return CURRENT.get() != null; }

    public static boolean isCancellationRequested() {
        Scope scope = CURRENT.get();
        return Thread.currentThread().isInterrupted() || (scope != null && scope.isCanceled());
    }

    static void checkCanceled() throws InterruptedIOException {
        if (isCancellationRequested()) throw new InterruptedIOException("Network task canceled");
    }

    static Response execute(Call call) throws IOException {
        checkCanceled();
        Scope scope = CURRENT.get();
        if (scope != null) scope.add(call);
        return call.execute();
    }

    private static final class Scope {
        private final Set<Call> calls = new HashSet<>();
        private boolean canceled;

        synchronized boolean isCanceled() { return canceled; }

        synchronized void add(Call call) throws InterruptedIOException {
            if (canceled) {
                call.cancel();
                throw new InterruptedIOException("Network task canceled");
            }
            calls.add(call);
        }

        void cancel() {
            Set<Call> owned;
            synchronized (this) {
                canceled = true;
                owned = new HashSet<>(calls);
                calls.clear();
            }
            for (Call call : owned) call.cancel();
        }
    }
}
