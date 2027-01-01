package io.frankheat.gingersnap;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.widget.LinearLayout;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;

/** Shared destination and request/session navigation row for tool editors. */
@android.annotation.SuppressLint("ViewConstructor")
final class EditorContextBar extends LinearLayout {
    EditorContextBar(Context context) {
        super(context);
        setGravity(Gravity.CENTER_VERTICAL);
        int inset = getResources().getDimensionPixelSize(R.dimen.tool_content_inset);
        setPadding(inset, 0, inset, 0);
        setBackgroundColor(
                MaterialColors.getColor(
                        this, com.google.android.material.R.attr.colorSurfaceContainerLow));
    }

    static MaterialButton action(
            Context context, int id, int icon, int description, Runnable click) {
        var button = picker(context, id, click);
        button.setText("");
        button.setIconResource(icon);
        button.setIconSize(Math.round(20 * context.getResources().getDisplayMetrics().density));
        button.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        button.setIconPadding(0);
        button.setBackgroundTintList(ColorStateList.valueOf(android.graphics.Color.TRANSPARENT));
        button.setContentDescription(context.getString(description));
        button.setTooltipText(context.getString(description));
        return button;
    }

    static MaterialButton sessionPicker(Context context, int id, Runnable choose) {
        float density = context.getResources().getDisplayMetrics().density;
        var button = picker(context, id, choose);
        int width = Math.round(80 * density);
        int padding = Math.round(12 * density);
        button.setMinWidth(width);
        button.setMinimumWidth(width);
        button.setPadding(padding, 0, padding, 0);
        button.setGravity(Gravity.CENTER);
        button.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_END);
        button.setIconPadding(Math.round(5 * density));
        button.setInsetTop(Math.round(6 * density));
        button.setInsetBottom(Math.round(6 * density));
        button.setCornerRadius(Math.round(18 * density));
        button.setBackgroundTintList(
                ColorStateList.valueOf(
                        MaterialColors.getColor(
                                button,
                                com.google.android.material.R.attr.colorSurfaceContainerHigh)));
        return button;
    }

    static MaterialButton picker(Context context, int id, Runnable choose) {
        float density = context.getResources().getDisplayMetrics().density;
        var button =
                new MaterialButton(
                        new androidx.appcompat.view.ContextThemeWrapper(
                                context, R.style.ThemeOverlay_Gingersnap_TextButton));
        button.setId(id);
        button.setAllCaps(false);
        button.setSingleLine(true);
        button.setEllipsize(android.text.TextUtils.TruncateAt.END);
        button.setMaxWidth(Math.round(150 * density));
        button.setMinWidth(Math.round(48 * density));
        button.setMinimumWidth(Math.round(48 * density));
        button.setPadding(Math.round(8 * density), 0, Math.round(8 * density), 0);
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setTextSize(14);
        button.setIconResource(R.drawable.ic_down);
        button.setIconSize(Math.round(16 * density));
        button.setIconGravity(MaterialButton.ICON_GRAVITY_END);
        button.setIconPadding(Math.round(4 * density));
        button.setOnClickListener(v -> choose.run());
        return button;
    }
}
