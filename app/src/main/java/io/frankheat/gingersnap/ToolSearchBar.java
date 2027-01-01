package io.frankheat.gingersnap;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.widget.LinearLayout;
import androidx.annotation.IdRes;
import androidx.annotation.StringRes;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.textfield.TextInputEditText;

@android.annotation.SuppressLint("ViewConstructor")
final class ToolSearchBar extends LinearLayout {
    final TextInputEditText input;
    final com.google.android.material.button.MaterialButton clear;

    ToolSearchBar(Context context, @IdRes int id, @StringRes int hint) {
        super(context);
        setGravity(Gravity.CENTER_VERTICAL);
        float density = getResources().getDisplayMetrics().density;
        GradientDrawable surface = new GradientDrawable();
        surface.setCornerRadius(24 * density);
        surface.setColor(
                MaterialColors.getColor(
                        this, com.google.android.material.R.attr.colorSurfaceContainerHighest));
        setBackground(surface);

        input = new TextInputEditText(context);
        input.setId(id);
        input.setHint(hint);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO);
        input.setBackground(null);
        input.setGravity(Gravity.CENTER_VERTICAL);
        int inset = Math.round(16 * density);
        input.setPadding(inset, 0, inset, 0);
        input.setTextSize(16);
        input.setTextColor(
                MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface));
        input.setHintTextColor(
                MaterialColors.getColor(
                        this, com.google.android.material.R.attr.colorOnSurfaceVariant));
        int size = Math.round(48 * density);
        addView(input, new LayoutParams(0, size, 1));
        var widgets = new ScreenWidgets(context);
        clear =
                widgets.iconButton(
                        context.getString(R.string.ux_clear_search),
                        R.drawable.ic_close,
                        () -> input.setText(""));
        clear.setVisibility(GONE);
        addView(clear, new LayoutParams(size, size));
        widgets.watch(input, () -> clear.setVisibility(input.length() == 0 ? GONE : VISIBLE));
        input.setOnEditorActionListener(
                (v, action, event) -> {
                    if (action != EditorInfo.IME_ACTION_SEARCH) return false;
                    context.getSystemService(android.view.inputmethod.InputMethodManager.class)
                            .hideSoftInputFromWindow(v.getWindowToken(), 0);
                    v.clearFocus();
                    return true;
                });
    }
}
