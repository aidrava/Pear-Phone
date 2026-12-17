package com.foobnix.ui2.store;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.cardview.widget.CardView;
import androidx.core.widget.ImageViewCompat;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.foobnix.android.utils.Dips;
import com.foobnix.android.utils.TxtUtils;
import com.foobnix.model.AppState;
import com.foobnix.pdf.info.R;
import com.foobnix.ui2.adapter.BookStubDrawable;

public final class BookStoreTheme {

    private BookStoreTheme() {
    }

    public static boolean isDark() {
        int t = AppState.get().appTheme;
        return t == AppState.THEME_DARK || t == AppState.THEME_DARK_OLED;
    }

    public static boolean isInk() {
        return AppState.get().appTheme == AppState.THEME_INK;
    }

    public static int bgGrouped() {
        if (isInk()) {
            return Color.WHITE;
        }
        return isDark() ? 0xFF000000 : 0xFFF2F2F7;
    }

    public static int bgCard() {
        if (isInk()) {
            return Color.WHITE;
        }
        return isDark() ? 0xFF1C1C1E : 0xFFFFFFFF;
    }

    public static int bgSecondCard() {
        if (isInk()) {
            return 0xFFF2F2F7;
        }
        return isDark() ? 0xFF2C2C2E : 0xFFE5E5EA;
    }

    public static int textPrimary() {
        return isDark() ? 0xFFFFFFFF : 0xFF000000;
    }

    public static int textSecondary() {
        if (isInk()) {
            return 0xFF555555;
        }
        return isDark() ? 0xFF8D8D93 : 0xFF8A8A8E;
    }

    public static int accent() {
        if (isInk()) {
            return Color.BLACK;
        }
        return isDark() ? 0xFF0A84FF : 0xFF007AFF;
    }

    public static int hairline() {
        if (isInk()) {
            return Color.BLACK;
        }
        return isDark() ? 0xFF38383A : 0xFFC6C6C8;
    }

    public static int red() {
        if (isInk()) {
            return Color.BLACK;
        }
        return isDark() ? 0xFFFF453A : 0xFFFF3B30;
    }

    public static int green() {
        if (isInk()) {
            return Color.BLACK;
        }
        return isDark() ? 0xFF30D158 : 0xFF34C759;
    }

    public static GradientDrawable roundedBox(int fillColor, int radiusDp, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillColor);
        d.setCornerRadius(Dips.dpToPx(radiusDp));
        if (strokeColor != 0) {
            d.setStroke(Dips.DP_1, strokeColor);
        }
        return d;
    }

    public static void tint(ImageView iv, int color) {
        if (iv != null) {
            ImageViewCompat.setImageTintList(iv, ColorStateList.valueOf(color));
        }
    }

    public static void styleHeaderIcon(ImageView iv) {
        if (iv == null) {
            return;
        }
        iv.setBackground(roundedBox(bgSecondCard(), 18, isInk() ? hairline() : 0));
        tint(iv, accent());
    }

    public static void styleHeaderIconPlain(View v) {
        if (v == null) {
            return;
        }
        v.setBackgroundResource(R.drawable.bg_round_press);
        if (v instanceof ImageView) {
            tint((ImageView) v, accent());
        }
    }

    public static void styleHeaderTitle(TextView tv, int sizeSp) {
        if (tv == null) {
            return;
        }
        tv.setTextColor(textPrimary());
        tv.setAllCaps(false);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
    }

    public static void styleSearchField(EditText et) {
        if (et == null) {
            return;
        }
        et.setBackground(roundedBox(isDark() ? bgCard() : bgSecondCard(), 10, isInk() ? hairline() : 0));
        et.setTextColor(textPrimary());
        et.setHintTextColor(textSecondary());
        et.setTypeface(Typeface.DEFAULT);
    }

    public static void styleNoticePanel(View panel) {
        if (panel == null) {
            return;
        }
        LayerDrawable bg = new LayerDrawable(new Drawable[]{
                new ColorDrawable(hairline()),
                new ColorDrawable(bgCard())
        });
        bg.setLayerInset(1, 0, 0, 0, Dips.DP_1);
        panel.setBackground(bg);
        styleNoticeChildren(panel);
    }

    private static void styleNoticeChildren(View v) {
        int id = v.getId();
        if (id == R.id.onGrantMigrateButton || id == R.id.onGrantPermissionButton
                || id == R.id.onGrantLibreraButton || id == R.id.layoutErrorOnRestart) {
            v.setBackground(roundedBox(accent(), 18, 0));
            setChildrenWhite(v);
            return;
        }
        if (id == R.id.onGrantMigrateClose) {
            if (v instanceof ImageView) {
                tint((ImageView) v, textSecondary());
            }
            return;
        }
        if (v instanceof TextView) {
            ((TextView) v).setTextColor(textPrimary());
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                styleNoticeChildren(g.getChildAt(i));
            }
        }
    }

    private static void setChildrenWhite(View v) {
        if (v instanceof TextView) {
            ((TextView) v).setTextColor(Color.WHITE);
            v.setTag("keep_white");
        } else if (v instanceof ImageView) {
            if (v.getId() != R.id.onGrantMigrateIcon) {
                tint((ImageView) v, Color.WHITE);
            }
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                setChildrenWhite(g.getChildAt(i));
            }
        }
    }

    public static void styleFlatCard(View view) {
        if (!(view instanceof CardView)) {
            return;
        }
        CardView card = (CardView) view;
        card.setCardBackgroundColor(bgCard());
        card.setCardElevation(0f);
        card.setRadius(Dips.dpToPx(12));
        if (isInk()) {
            card.setForeground(roundedBox(Color.TRANSPARENT, 12, hairline()));
        } else {
            card.setForeground(null);
        }
    }

    public static void roundCover(final ImageView iv, final int radiusDp) {
        iv.setClipToOutline(true);
        iv.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), Dips.dpToPx(radiusDp));
            }
        });
    }

    public static void loadCover(ImageView iv, String url, int stubWidthDp, String tag) {
        String label = TxtUtils.isNotEmpty(tag) ? tag : "EPUB";
        Drawable stub = new BookStubDrawable(label, Dips.dpToPx(stubWidthDp));
        if (TxtUtils.isNotEmpty(url)) {
            Glide.with(iv)
                    .load(url)
                    .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)
                    .placeholder(stub)
                    .error(stub)
                    .into(iv);
        } else {
            Glide.with(iv).clear(iv);
            iv.setImageDrawable(stub);
        }
    }
}
