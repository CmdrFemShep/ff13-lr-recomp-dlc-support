package com.lrrecomp.android;

import android.content.Context;

/** CT bridge implemented by the normal game library; it never loads a separate library. */
final class CtNative {
    static final int FAST_KILL = 8;
    static final int INFINITE_ATB = 16;
    static final int INFINITE_GIL = 32;
    static final int ITEM_QUANTITY = 64;
    static final int EXTRA_MASK = FAST_KILL | INFINITE_ATB | INFINITE_GIL;
    static final int CAPABILITY_MASK = EXTRA_MASK | ITEM_QUANTITY;

    private CtNative() {}

    static native int nativeCapabilities();
    static native String nativeStatus();
    static native void nativeSetFlags(int flags);
    static native String nativeSelection();
    static native int nativeSetQuantity(int quantity);
    static native String nativeQuantityResult(int requestId);

    /** Small boundary used by the view's host tests without loading the native game. */
    interface Access {
        int capabilities();
        String status();
        boolean setExtraFlags(int flags);
        String selection();
        int requestQuantity(int quantity);
        String quantityResult(int requestId);
    }

    static final Access GAME = new Access() {
        @Override public int capabilities() { return CtNative.capabilities(); }
        @Override public String status() { return CtNative.status(); }
        @Override public boolean setExtraFlags(int flags) { return CtNative.setExtraFlags(flags); }
        @Override public String selection() { return CtNative.selection(); }
        @Override public int requestQuantity(int quantity) { return CtNative.requestQuantity(quantity); }
        @Override public String quantityResult(int requestId) { return CtNative.quantityResult(requestId); }
    };

    static int capabilities() {
        try { return nativeCapabilities() & CAPABILITY_MASK; }
        catch (LinkageError | RuntimeException e) { return 0; }
    }

    static String status() {
        try {
            String text = nativeStatus();
            return text != null ? text : "Waiting for game data";
        } catch (LinkageError | RuntimeException e) { return "Additional controls unavailable"; }
    }

    static boolean setExtraFlags(int flags) {
        int requested = flags & EXTRA_MASK;
        if ((requested & ~capabilities()) != 0) return false;
        try { nativeSetFlags(requested); return true; }
        catch (LinkageError | RuntimeException e) { return false; }
    }

    /** Reapply saved requests before SDL_main; capabilities become known on later game frames. */
    static void applySavedFlags(Context context) {
        try { nativeSetFlags(CtState.extraFlags(context)); }
        catch (LinkageError | RuntimeException ignored) {
            // An older native library still supports the original three controls.
        }
    }

    static String selection() {
        try {
            String text = nativeSelection();
            return text != null ? text : "No stackable item selected.";
        } catch (LinkageError | RuntimeException e) { return "No stackable item selected."; }
    }

    /** Positive result is a queued request token; no guest memory is read by the UI thread. */
    static int requestQuantity(int quantity) {
        if (quantity < 1 || quantity > 99 || (capabilities() & ITEM_QUANTITY) == 0) return 0;
        try { return nativeSetQuantity(quantity); }
        catch (LinkageError | RuntimeException e) { return 0; }
    }

    /** Null means pending; a nonpositive token asks native code for its rejection message. */
    static String quantityResult(int requestId) {
        try { return nativeQuantityResult(requestId); }
        catch (LinkageError | RuntimeException e) { return "Quantity was not changed: controls unavailable."; }
    }
}
