package android.os;
public final class Handler {
    public Handler(Looper looper) { }
    public boolean post(Runnable action) { action.run(); return true; }
    public boolean postAtTime(Runnable action, Object token, long time) { return true; }
    public boolean postDelayed(Runnable action, long delay) { return true; }
    public void removeCallbacks(Runnable action) { }
    public void removeCallbacksAndMessages(Object token) { }
}
