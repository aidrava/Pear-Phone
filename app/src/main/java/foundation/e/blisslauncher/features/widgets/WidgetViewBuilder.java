package foundation.e.blisslauncher.features.widgets;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.os.Bundle;
import android.widget.LinearLayout;
import androidx.annotation.NonNull;
import foundation.e.blisslauncher.BlissLauncher;
import foundation.e.blisslauncher.R;
import foundation.e.blisslauncher.core.customviews.RoundedWidgetView;
import foundation.e.blisslauncher.core.utils.ThemesKt;
import foundation.e.blisslauncher.features.launcher.LauncherActivity;
import timber.log.Timber;

public class WidgetViewBuilder {

    private static final String TAG = "WidgetViewBuilder";

    public static final String WIDGET_OPTION_DARK_TEXT = "foundation.e.blisslauncher.WIDGET_OPTION_DARK_TEXT";

    public static RoundedWidgetView create(LauncherActivity launcherActivity,
            @NonNull RoundedWidgetView roundedWidgetView) {
        if (BlissLauncher.getApplication(launcherActivity).getAppWidgetHost() == null)
            return null;
        roundedWidgetView.post(
                () -> updateWidgetOption(launcherActivity, roundedWidgetView, roundedWidgetView.getAppWidgetInfo()));

        // Most widgets fill the height they are given and collapse with WRAP_CONTENT, so start from their own minimum.
        AppWidgetProviderInfo provider = roundedWidgetView.getAppWidgetInfo();
        boolean own = provider == null || provider.provider.getPackageName().equals(launcherActivity.getPackageName());
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                own ? LinearLayout.LayoutParams.WRAP_CONTENT
                        : Math.max(provider.minHeight,
                                (int) (64 * launcherActivity.getResources().getDisplayMetrics().density)));
        int margin = launcherActivity.getResources().getDimensionPixelSize(R.dimen.widget_margin);
        layoutParams.setMargins(0, margin, 0, margin);
        roundedWidgetView.setLayoutParams(layoutParams);

        roundedWidgetView.setOnLongClickListener(v -> {
            AppWidgetProviderInfo widgetProviderInfo = roundedWidgetView.getAppWidgetInfo();
            if ((widgetProviderInfo.resizeMode
                    & AppWidgetProviderInfo.RESIZE_VERTICAL) == AppWidgetProviderInfo.RESIZE_VERTICAL) {
                launcherActivity.showWidgetResizeContainer(roundedWidgetView);
            } else {
                Timber.tag(TAG).i(launcherActivity.getString(R.string.widget_is_not_resizable));
            }
            return true;
        });

        return roundedWidgetView;
    }

    private static void updateWidgetOption(Context context, RoundedWidgetView roundedWidgetView,
            AppWidgetProviderInfo info) {
        Bundle newOps = new Bundle();
        // These options are in dp, the launcher's own sizes in px.
        float density = context.getResources().getDisplayMetrics().density;
        int width = (int) (BlissLauncher.getApplication(context).getDeviceProfile().getMaxWidgetWidth() / density);
        int height = (int) ((roundedWidgetView.getHeight() > 0 ? roundedWidgetView.getHeight() : info.minHeight)
                / density);
        newOps.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, width);
        newOps.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, width);
        newOps.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, height);
        newOps.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, height);
        newOps.putBoolean(WIDGET_OPTION_DARK_TEXT, ThemesKt.isWorkspaceDarkText(context));
        roundedWidgetView.updateAppWidgetOptions(newOps);
    }
}
