package com.lrrecomp.android;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Touch-only controls on the companion display; the Presentation never takes gamepad focus. */
final class CtPanel extends FrameLayout {
    private static final int INK = Color.rgb(236, 241, 248);
    private static final int MUTED = Color.rgb(177, 190, 207);
    private static final int ACCENT = Color.rgb(116, 213, 226);
    private static final int[] BITS = {
        CtState.INFINITE_HEALTH, CtNative.FAST_KILL, CtNative.INFINITE_ATB,
        CtNative.INFINITE_GIL, CtState.INFINITE_EP, CtState.FREEZE_TIMER
    };
    private static final String[] LABELS = {
        "Infinite Health", "Fast Kill", "Infinite ATB", "Infinite Gil", "Infinite EP", "Freeze Timer"
    };

    private final RuntimeActivity activity;
    private final CtNative.Access nativeApi;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final CheckBox[] switches = new CheckBox[BITS.length];
    private final ScrollView panel;
    private final Button ct;
    private final TextView helperStatus;
    private final TextView selectedItem;
    private final TextView result;
    private final TextView quantityText;
    private final Button setQuantity;
    private boolean updating;
    private boolean attached;
    private int quantity;
    private int pendingChange;
    private int quantityRequest;
    private long quantityRequestedAt;
    private static final long QUANTITY_POLL_WINDOW_MS = 5000;
    private final Runnable pollQuantity = new Runnable() {
        @Override public void run() {
            if (!attached || panel.getVisibility() != VISIBLE || quantityRequest == 0) return;
            checkQuantityResult();
            if (quantityRequest != 0 && SystemClock.uptimeMillis() - quantityRequestedAt < QUANTITY_POLL_WINDOW_MS) {
                handler.postDelayed(this, 50);
            } else if (quantityRequest != 0) {
                result.setText("Quantity request is still pending. Resume the game to finish it.");
            }
        }
    };
    private final Runnable repeatStep = new Runnable() {
        @Override public void run() {
            if (!attached || pendingChange == 0) return;
            changeQuantity(pendingChange);
            handler.postDelayed(this, 80);
        }
    };
    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            if (!attached || panel.getVisibility() != VISIBLE) return;
            refreshState();
            handler.postDelayed(this, 750);
        }
    };

    CtPanel(Context displayContext, RuntimeActivity activity, View companion) {
        this(displayContext, activity, companion, CtNative.GAME);
    }

    CtPanel(Context displayContext, RuntimeActivity activity, View companion, CtNative.Access nativeApi) {
        super(displayContext);
        this.activity = activity;
        this.nativeApi = nativeApi;
        setFocusable(false);
        addView(companion, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        panel = new ScrollView(displayContext);
        panel.setContentDescription("CT controls");
        panel.setFillViewport(false);
        panel.setFocusable(false);
        panel.setBackground(background(Color.argb(246, 15, 24, 37), 14));
        FrameLayout.LayoutParams panelParams = new FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        panelParams.setMargins(dp(16), dp(16), dp(16), dp(82));
        panel.setVisibility(GONE);
        addView(panel, panelParams);

        LinearLayout contents = new LinearLayout(displayContext);
        contents.setOrientation(LinearLayout.VERTICAL);
        contents.setPadding(dp(18), dp(12), dp(18), dp(14));
        panel.addView(contents);
        LinearLayout titleRow = row();
        TextView title = text("CT", 21, INK);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        titleRow.addView(title, new LinearLayout.LayoutParams(0, dp(44), 1));
        Button close = button("Close");
        close.setContentDescription("Close CT controls");
        close.setOnClickListener(v -> setOpen(false));
        titleRow.addView(close, new LinearLayout.LayoutParams(dp(92), dp(44)));
        contents.addView(titleRow);

        helperStatus = text("Waiting for game data", 12, MUTED);
        contents.addView(helperStatus);
        for (int r = 0; r < 3; r++) {
            LinearLayout toggleRow = row();
            for (int c = 0; c < 2; c++) {
                int index = r * 2 + c;
                CheckBox checkbox = new CheckBox(displayContext);
                checkbox.setText(LABELS[index]);
                checkbox.setTextSize(15);
                checkbox.setTextColor(INK);
                checkbox.setButtonTintList(android.content.res.ColorStateList.valueOf(ACCENT));
                checkbox.setMinHeight(dp(48));
                checkbox.setFocusable(false);
                checkbox.setOnCheckedChangeListener((view, checked) -> {
                    if (!updating) changeFlag(BITS[index], checked);
                });
                switches[index] = checkbox;
                toggleRow.addView(checkbox, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
            }
            contents.addView(toggleRow);
        }

        TextView quantityTitle = text("Set Selected Item Quantity", 17, INK);
        quantityTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        quantityTitle.setPadding(0, dp(12), 0, dp(6));
        contents.addView(quantityTitle);
        TextView help = text("Highlight a stackable item in Inventory.", 13, MUTED);
        contents.addView(help);
        selectedItem = text("No stackable item selected.", 13, INK);
        selectedItem.setPadding(0, dp(8), 0, dp(8));
        contents.addView(selectedItem);

        quantity = CtState.quantity(activity);
        LinearLayout stepper = row();
        stepper.setGravity(Gravity.CENTER);
        Button lessTen = stepButton("−10", -10);
        Button less = stepButton("−", -1);
        Button more = stepButton("+", 1);
        Button moreTen = stepButton("+10", 10);
        quantityText = text(Integer.toString(quantity), 23, INK);
        quantityText.setGravity(Gravity.CENTER);
        quantityText.setContentDescription("Desired item quantity");
        stepper.addView(lessTen, new LinearLayout.LayoutParams(0, dp(48), 1));
        stepper.addView(less, new LinearLayout.LayoutParams(0, dp(48), 1));
        stepper.addView(quantityText, new LinearLayout.LayoutParams(0, dp(48), 1.4f));
        stepper.addView(more, new LinearLayout.LayoutParams(0, dp(48), 1));
        stepper.addView(moreTen, new LinearLayout.LayoutParams(0, dp(48), 1));
        contents.addView(stepper);

        LinearLayout presets = row();
        for (int preset : new int[] {1, 10, 50, 99}) {
            Button choose = button(Integer.toString(preset));
            choose.setContentDescription("Choose quantity " + preset);
            choose.setOnClickListener(v -> setDesiredQuantity(preset));
            presets.addView(choose, new LinearLayout.LayoutParams(0, dp(42), 1));
        }
        contents.addView(presets);

        LinearLayout actions = row();
        Button refreshItem = button("Refresh selection");
        refreshItem.setOnClickListener(v -> refreshState());
        actions.addView(refreshItem, new LinearLayout.LayoutParams(0, dp(48), 1));
        setQuantity = button("Set quantity");
        setQuantity.setOnClickListener(v -> applyQuantity());
        actions.addView(setQuantity, new LinearLayout.LayoutParams(0, dp(48), 1));
        contents.addView(actions);
        result = text("All cheats are off until enabled. Quantity changes are saved by the game.", 12, MUTED);
        result.setPadding(0, dp(8), 0, 0);
        contents.addView(result);

        ct = button("CT");
        ct.setTextSize(18);
        ct.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        ct.setContentDescription("Open CT controls");
        ct.setBackground(background(Color.argb(240, 27, 58, 73), 13));
        FrameLayout.LayoutParams ctParams = new FrameLayout.LayoutParams(dp(72), dp(54), Gravity.BOTTOM | Gravity.END);
        ctParams.setMargins(dp(16), dp(12), dp(16), dp(16));
        addView(ct, ctParams);
        ct.setOnClickListener(v -> setOpen(panel.getVisibility() != VISIBLE));
    }

    private void changeFlag(int bit, boolean on) {
        int before = CtState.flags(activity);
        int next = CtState.with(before, bit, on);
        if ((bit & CtNative.EXTRA_MASK) != 0) {
            // A saved flag from another native build must not block turning a supported control off.
            next = (next & Cheats.MASK) | (next & CtNative.EXTRA_MASK & nativeApi.capabilities());
            if (!nativeApi.setExtraFlags(next & CtNative.EXTRA_MASK)) {
                result.setText("This control is unavailable for this game build. No change was applied.");
                refreshState();
                return;
            }
            CtState.saveExtraFlags(activity, next);
        } else {
            activity.applyCheats(next & 7);
        }
        result.setText(labelFor(bit) + (on ? " enabled." : " disabled."));
        refreshState();
    }

    private static String labelFor(int bit) {
        for (int i = 0; i < BITS.length; i++) if (BITS[i] == bit) return LABELS[i];
        return "Control";
    }

    private void refreshState() {
        int capabilities = nativeApi.capabilities();
        int flags = CtState.flags(activity);
        updating = true;
        for (int i = 0; i < BITS.length; i++) {
            boolean supported = (BITS[i] & Cheats.MASK) != 0 || (capabilities & BITS[i]) != 0;
            switches[i].setEnabled(supported);
            switches[i].setChecked(supported && (flags & BITS[i]) != 0);
        }
        updating = false;
        helperStatus.setText(nativeApi.status());
        selectedItem.setText(nativeApi.selection());
        if (quantityRequest != 0) checkQuantityResult();
        setQuantity.setEnabled(quantityRequest == 0 && (capabilities & CtNative.ITEM_QUANTITY) != 0);
    }

    private void applyQuantity() {
        if (quantityRequest != 0) return;
        int request = nativeApi.requestQuantity(quantity);
        if (request <= 0) {
            String message = nativeApi.quantityResult(request);
            result.setText(message != null ? message : "Highlight an owned stackable item in Inventory; no quantity changed.");
            return;
        }
        quantityRequest = request;
        quantityRequestedAt = SystemClock.uptimeMillis();
        setQuantity.setEnabled(false);
        result.setText("Quantity change queued for the selected item.");
        // Native code only queues here; the game thread rechecks the selection and writes once.
        // Polling asks for that request's result, and never submits the change again.
        handler.removeCallbacks(pollQuantity);
        if (attached) handler.post(pollQuantity);
    }

    private void checkQuantityResult() {
        if (quantityRequest == 0) return;
        String message = nativeApi.quantityResult(quantityRequest);
        if (message != null) {
            quantityRequest = 0;
            handler.removeCallbacks(pollQuantity);
            result.setText(message);
            setQuantity.setEnabled((nativeApi.capabilities() & CtNative.ITEM_QUANTITY) != 0);
        }
    }

    private Button stepButton(String label, int step) {
        Button button = button(label);
        button.setContentDescription((step > 0 ? "Increase" : "Decrease") + " quantity by " + Math.abs(step));
        button.setOnClickListener(v -> changeQuantity(step));
        button.setOnLongClickListener(v -> {
            pendingChange = step;
            handler.removeCallbacks(repeatStep);
            handler.post(repeatStep);
            return true;
        });
        button.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == android.view.MotionEvent.ACTION_UP
                    || event.getActionMasked() == android.view.MotionEvent.ACTION_CANCEL) {
                pendingChange = 0;
                handler.removeCallbacks(repeatStep);
            }
            return false;
        });
        return button;
    }

    private void changeQuantity(int step) { setDesiredQuantity(quantity + step); }

    private void setDesiredQuantity(int value) {
        quantity = CtState.boundQuantity(value);
        quantityText.setText(Integer.toString(quantity));
        CtState.saveQuantity(activity, quantity);
    }

    private void setOpen(boolean open) {
        panel.setVisibility(open ? VISIBLE : GONE);
        ct.setContentDescription(open ? "Close CT controls" : "Open CT controls");
        handler.removeCallbacks(refresh);
        if (open) {
            refreshState();
            if (attached) handler.postDelayed(refresh, 750);
        } else {
            pendingChange = 0;
            handler.removeCallbacks(repeatStep);
            handler.removeCallbacks(pollQuantity);
        }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        if (panel.getVisibility() == VISIBLE) handler.post(refresh);
    }

    @Override protected void onDetachedFromWindow() {
        attached = false;
        pendingChange = 0;
        handler.removeCallbacks(refresh);
        handler.removeCallbacks(repeatStep);
        handler.removeCallbacks(pollQuantity);
        super.onDetachedFromWindow();
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private TextView text(String value, float size, int color) {
        TextView view = new TextView(getContext());
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setFocusable(false);
        return view;
    }

    private Button button(String label) {
        Button button = new Button(getContext(), null, android.R.attr.borderlessButtonStyle);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextColor(INK);
        button.setTextSize(14);
        button.setPadding(dp(4), 0, dp(4), 0);
        button.setMinimumWidth(0);
        button.setMinWidth(0);
        button.setFocusable(false);
        return button;
    }

    private GradientDrawable background(int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        drawable.setStroke(dp(1), Color.argb(180, 79, 130, 149));
        return drawable;
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
