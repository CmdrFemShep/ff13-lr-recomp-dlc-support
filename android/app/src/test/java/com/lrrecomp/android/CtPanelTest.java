package com.lrrecomp.android;

import static org.junit.Assert.*;

import android.content.Context;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ScrollView;
import android.widget.TextView;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class CtPanelTest {
    private Context context;
    private RuntimeActivity activity;

    @Before public void cleanPreferences() {
        context = RuntimeEnvironment.getApplication();
        RuntimeActivity.renderPrefs(context).edit().clear().commit();
        context.getSharedPreferences("ct_controls", Context.MODE_PRIVATE).edit().clear().commit();
        // Attach the real Context without starting SDL or loading the native game.
        activity = Robolectric.buildActivity(RuntimeActivity.class).get();
    }

    private static final class Game implements CtNative.Access {
        int capabilities;
        int flags;
        int requestedQuantity;
        int submissions;
        String completion;
        String rejection = "Selection changed; no quantity changed.";
        int token = 7;
        @Override public int capabilities() { return capabilities; }
        @Override public String status() { return capabilities == 0 ? "Waiting for game data" : "Controls ready"; }
        @Override public boolean setExtraFlags(int value) {
            if ((value & ~capabilities) != 0) return false;
            flags = value;
            return true;
        }
        @Override public String selection() { return "Selected inventory item - slot 1, quantity 2"; }
        @Override public int requestQuantity(int quantity) {
            submissions++;
            requestedQuantity = quantity;
            return token;
        }
        @Override public String quantityResult(int request) { return request <= 0 ? rejection : completion; }
    }

    private static void layout(View view) {
        view.measure(View.MeasureSpec.makeMeasureSpec(1240, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 1240, 1080);
    }

    private static List<View> descendants(View view) {
        List<View> result = new ArrayList<>();
        result.add(view);
        if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++)
            result.addAll(descendants(((ViewGroup) view).getChildAt(i)));
        return result;
    }

    private static Button button(View root, String text) {
        for (View view : descendants(root)) if (view instanceof Button
                && text.contentEquals(((Button) view).getText())) return (Button) view;
        throw new AssertionError("Missing button " + text);
    }

    private static CheckBox toggle(View root, String text) {
        for (View view : descendants(root)) if (view instanceof CheckBox
                && text.contentEquals(((CheckBox) view).getText())) return (CheckBox) view;
        throw new AssertionError("Missing switch " + text);
    }

    private static boolean shows(View root, String text) {
        for (View view : descendants(root)) if (view instanceof TextView
                && text.contentEquals(((TextView) view).getText())) return true;
        return false;
    }

    private CtPanel panel(Game game) {
        CtPanel panel = new CtPanel(context, activity, new View(context), game);
        layout(panel);
        button(panel, "CT").performClick();
        return panel;
    }

    @Test public void closedPanelPreservesCompanionTouchAndPlacesCtAtBottomRight() {
        final int[] touches = {0};
        View companion = new View(context) {
            @Override public boolean onTouchEvent(MotionEvent event) { touches[0]++; return true; }
        };
        CtPanel panel = new CtPanel(context, activity, companion, new Game());
        layout(panel);
        Button ct = button(panel, "CT");
        assertFalse(panel.isFocusable());
        assertFalse(ct.isFocusable());
        assertTrue(ct.getRight() > 1000);
        assertTrue(ct.getBottom() > 1000);
        MotionEvent down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 350, 350, 0);
        MotionEvent up = MotionEvent.obtain(0, 10, MotionEvent.ACTION_UP, 350, 350, 0);
        try {
            assertTrue(panel.dispatchTouchEvent(down));
            assertTrue(panel.dispatchTouchEvent(up));
            assertEquals(2, touches[0]);
        } finally { down.recycle(); up.recycle(); }
    }

    @Test public void sixSwitchesDefaultOffAndMissingCapabilitiesLeaveOriginalControlsAvailable() {
        CtPanel panel = panel(new Game());
        int count = 0;
        for (View view : descendants(panel)) if (view instanceof CheckBox) {
            count++;
            assertFalse(((CheckBox) view).isChecked());
        }
        assertEquals(6, count);
        assertEquals(0, CtState.flags(activity));
        assertTrue(toggle(panel, "Infinite Health").isEnabled());
        assertTrue(toggle(panel, "Infinite EP").isEnabled());
        assertTrue(toggle(panel, "Freeze Timer").isEnabled());
        assertFalse(toggle(panel, "Fast Kill").isEnabled());
        assertFalse(toggle(panel, "Infinite ATB").isEnabled());
        assertFalse(toggle(panel, "Infinite Gil").isEnabled());
        assertFalse(button(panel, "Set quantity").isEnabled());
        button(panel, "Close").performClick();
        for (View view : descendants(panel)) if (view instanceof ScrollView)
            assertEquals(View.GONE, view.getVisibility());
    }

    @Test public void extraSwitchesToggleBackOffWithoutReplacingOriginalCheats() {
        Cheats.save(RuntimeActivity.renderPrefs(context), 5);
        Game game = new Game();
        game.capabilities = CtNative.EXTRA_MASK;
        CtPanel panel = panel(game);
        CheckBox fastKill = toggle(panel, "Fast Kill");
        fastKill.performClick();
        assertTrue(fastKill.isChecked());
        assertEquals(CtNative.FAST_KILL, game.flags);
        assertEquals(13, CtState.flags(activity));
        assertEquals(5, Cheats.saved(RuntimeActivity.renderPrefs(context)));
        fastKill.performClick();
        assertFalse(fastKill.isChecked());
        assertEquals(0, game.flags);
        assertEquals(5, CtState.flags(activity));
    }

    @Test public void openingAgainRefreshesCapabilitiesAfterTheGameStarts() {
        Game game = new Game();
        CtPanel panel = panel(game);
        assertFalse(toggle(panel, "Fast Kill").isEnabled());
        game.capabilities = CtNative.FAST_KILL | CtNative.ITEM_QUANTITY;
        button(panel, "Close").performClick();
        button(panel, "CT").performClick();
        assertTrue(toggle(panel, "Fast Kill").isEnabled());
        assertFalse(toggle(panel, "Infinite ATB").isEnabled());
        assertTrue(button(panel, "Set quantity").isEnabled());
    }

    @Test public void openPanelRefreshesCapabilitiesAsGuestDataBecomesAvailable() {
        Game game = new Game();
        CtPanel panel = panel(game);
        panel.onAttachedToWindow();
        assertFalse(toggle(panel, "Fast Kill").isEnabled());
        game.capabilities = CtNative.FAST_KILL;
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(800));
        assertTrue(toggle(panel, "Fast Kill").isEnabled());
        panel.onDetachedFromWindow();
    }

    @Test public void unsupportedSavedFlagCannotBlockTurningASupportedControlOff() {
        CtState.saveExtraFlags(activity, CtNative.FAST_KILL | CtNative.INFINITE_ATB);
        Game game = new Game();
        game.capabilities = CtNative.FAST_KILL;
        CtPanel panel = panel(game);
        assertTrue(toggle(panel, "Fast Kill").isChecked());
        assertFalse(toggle(panel, "Infinite ATB").isEnabled());
        toggle(panel, "Fast Kill").performClick();
        assertFalse(toggle(panel, "Fast Kill").isChecked());
        assertEquals(0, CtState.extraFlags(activity));
        assertEquals(0, game.flags);
    }

    @Test public void desiredQuantityStaysWithinStackBounds() {
        CtPanel panel = panel(new Game());
        button(panel, "99").performClick();
        button(panel, "+").performClick();
        assertEquals(99, CtState.quantity(activity));
        button(panel, "1").performClick();
        button(panel, "−").performClick();
        assertEquals(1, CtState.quantity(activity));
        CtState.saveQuantity(activity, 9999);
        assertEquals(99, CtState.quantity(activity));
        CtState.saveExtraFlags(activity, -1);
        assertEquals(CtNative.EXTRA_MASK, CtState.extraFlags(activity));
        assertEquals(0, CtNative.requestQuantity(100));
        assertEquals(0, CtNative.requestQuantity(0));
    }

    @Test public void quantityQueuesOnlyOnceAndKeepsPendingStateUntilNativeCompletion() {
        Game game = new Game();
        game.capabilities = CtNative.ITEM_QUANTITY;
        CtPanel panel = panel(game);
        panel.onAttachedToWindow();
        Button apply = button(panel, "Set quantity");
        button(panel, "50").performClick();
        apply.performClick();
        assertEquals(1, game.submissions);
        assertEquals(50, game.requestedQuantity);
        assertFalse(apply.isEnabled());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(6));
        assertTrue(shows(panel, "Quantity request is still pending. Resume the game to finish it."));
        assertFalse(apply.isEnabled());
        assertEquals(1, game.submissions);
        button(panel, "Close").performClick();
        game.completion = "Set selected item to 50.";
        button(panel, "CT").performClick();
        assertTrue(shows(panel, game.completion));
        assertTrue(apply.isEnabled());
        assertEquals(1, game.submissions);
        panel.onDetachedFromWindow();
    }

    @Test public void rejectedQuantityDoesNotEnterPendingState() {
        Game game = new Game();
        game.capabilities = CtNative.ITEM_QUANTITY;
        game.token = 0;
        CtPanel panel = panel(game);
        button(panel, "Set quantity").performClick();
        assertEquals(1, game.submissions);
        assertTrue(shows(panel, game.rejection));
        assertTrue(button(panel, "Set quantity").isEnabled());
    }

    @Test public void bridgeUsesTheExistingGameLibraryAndGracefullyHandlesAnOlderNativeBuild() {
        assertEquals(Arrays.asList("c++_shared", "SDL3", "rexruntime", "rexgpu-xenos", "main"),
            Arrays.asList(activity.getLibraries()));
        assertEquals(0, CtNative.capabilities());
        assertNotNull(CtNative.status());
        assertFalse(CtNative.setExtraFlags(CtNative.FAST_KILL));
        CtNative.applySavedFlags(activity); // No JNI libraries in host tests; original controls survive.
    }
}
