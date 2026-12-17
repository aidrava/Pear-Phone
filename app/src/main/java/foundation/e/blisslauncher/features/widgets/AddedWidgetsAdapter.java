package foundation.e.blisslauncher.features.widgets;

import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import foundation.e.blisslauncher.R;
import java.util.ArrayList;
import java.util.List;

public class AddedWidgetsAdapter extends RecyclerView.Adapter<AddedWidgetsAdapter.WidgetsViewHolder> {

    private Context mContext;
    private int mDensity;
    private List<Widget> mAppWidgetProviderInfos = new ArrayList<>();

    private OnActionClickListener mOnActionClickListener;
    private static final String TAG = "AddedWidgetsAdapter";

    public AddedWidgetsAdapter(Context context, int density) {
        this.mContext = context;
        mDensity = density;
        mOnActionClickListener = (OnActionClickListener) mContext;
    }

    @NonNull
    @Override
    public WidgetsViewHolder onCreateViewHolder(@NonNull ViewGroup viewGroup, int i) {
        View view = LayoutInflater.from(mContext).inflate(R.layout.item_added_widget, viewGroup, false);
        WidgetsViewHolder widgetsViewHolder = new WidgetsViewHolder(view);
        widgetsViewHolder.actionBtn.setImageResource(R.drawable.ic_remove_widget_red_24dp);
        widgetsViewHolder.actionBtn.setOnClickListener(v -> {
            int position = widgetsViewHolder.getAdapterPosition();
            if (position != RecyclerView.NO_POSITION) {
                Widget widget = mAppWidgetProviderInfos.get(position);
                mAppWidgetProviderInfos.remove(position);
                mOnActionClickListener.removeWidget(widget.id);
                notifyItemRemoved(position);
            }
        });
        return widgetsViewHolder;
    }

    @Override
    public void onBindViewHolder(@NonNull WidgetsViewHolder widgetsViewHolder, int i) {
        AppWidgetProviderInfo info = mAppWidgetProviderInfos.get(i).info;
        String pkg = info.provider.getPackageName();
        foundation.e.blisslauncher.core.Style.setIcon(widgetsViewHolder.icon, pkg, info.loadIcon(mContext, mDensity));
        widgetsViewHolder.app.setText(foundation.e.blisslauncher.core.Style.appName(mContext, pkg));
        widgetsViewHolder.label.setText(info.loadLabel(mContext.getPackageManager()));
    }

    @Override
    public int getItemCount() {
        return mAppWidgetProviderInfos.size();
    }

    public void setAppWidgetProviderInfos(List<Widget> appWidgetProviderInfos) {
        this.mAppWidgetProviderInfos = appWidgetProviderInfos;
        notifyDataSetChanged();
    }

    public static class WidgetsViewHolder extends RecyclerView.ViewHolder {

        ImageView icon;
        TextView label;
        TextView app;
        ImageView actionBtn;

        public WidgetsViewHolder(@NonNull View itemView) {
            super(itemView);
            icon = itemView.findViewById(R.id.widget_icon);
            label = itemView.findViewById(R.id.widget_label);
            app = itemView.findViewById(R.id.widget_app);
            actionBtn = itemView.findViewById(R.id.action_image_view);
        }
    }

    interface OnActionClickListener {
        void removeWidget(int id);
    }
}
