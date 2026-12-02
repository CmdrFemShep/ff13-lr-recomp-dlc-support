package com.lrrecomp.android;

import android.content.Context;
import android.content.SharedPreferences;

/** Additional CT settings are separate from the original three-bit Cheats preferences. */
final class CtState {
    static final int INFINITE_EP = 1;
    static final int FREEZE_TIMER = 2;
    static final int INFINITE_HEALTH = 4;
    static final int MASK = Cheats.MASK | CtNative.EXTRA_MASK;
    private static final String PREFS = "ct_controls";

    private CtState() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static int extraFlags(Context context) {
        return prefs(context).getInt("extra_flags", 0) & CtNative.EXTRA_MASK;
    }

    static int flags(Context context) {
        return Cheats.saved(RuntimeActivity.renderPrefs(context)) | extraFlags(context);
    }

    static void saveExtraFlags(Context context, int flags) {
        prefs(context).edit().putInt("extra_flags", flags & CtNative.EXTRA_MASK).apply();
    }

    static int quantity(Context context) { return boundQuantity(prefs(context).getInt("quantity", 99)); }

    static void saveQuantity(Context context, int quantity) {
        prefs(context).edit().putInt("quantity", boundQuantity(quantity)).apply();
    }

    static int boundQuantity(int value) { return Math.max(1, Math.min(99, value)); }

    static int with(int flags, int bit, boolean on) {
        return (on ? flags | bit : flags & ~bit) & MASK;
    }
}
