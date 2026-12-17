package de.danoeh.antennapod.ui.screen.drawer;

import de.danoeh.antennapod.ui.screen.AddFeedFragment;
import de.danoeh.antennapod.ui.screen.PearSearchFragment;
import de.danoeh.antennapod.ui.screen.home.HomeFragment;
import de.danoeh.antennapod.ui.screen.subscriptions.SubscriptionFragment;
import android.util.Log;
import android.view.Menu;
import android.view.View;
import androidx.annotation.IdRes;
import com.google.android.material.badge.BadgeDrawable;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.internal.ViewUtils;
import com.google.android.material.navigation.NavigationBarView;
import de.danoeh.antennapod.R;
import de.danoeh.antennapod.event.FeedItemEvent;
import de.danoeh.antennapod.event.FeedListUpdateEvent;
import de.danoeh.antennapod.model.feed.FeedItemFilter;
import de.danoeh.antennapod.storage.database.DBReader;
import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;
import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;


public class BottomNavigation {
    private static final String TAG = "BottomNavigation";

    private static final String[] TABS = {
            HomeFragment.TAG, AddFeedFragment.TAG, SubscriptionFragment.TAG, PearSearchFragment.TAG};

    private final BottomNavigationView bottomNavigationView;

    private Disposable bottomNavigationBadgeLoader = null;

    public BottomNavigation(BottomNavigationView bottomNavigationView) {
        this.bottomNavigationView = bottomNavigationView;
        ViewUtils.doOnApplyWindowInsets(bottomNavigationView, (view, insets, initialPadding) -> insets);
    }

    public void buildMenu() {
        Menu menu = bottomNavigationView.getMenu();
        menu.clear();
        for (String tag : TABS) {
            menu.add(0, NavigationNames.getBottomNavigationItemId(tag),
                    0, NavigationNames.getShortLabel(tag)).setIcon(NavigationNames.getDrawable(tag));
        }
        bottomNavigationView.setOnItemSelectedListener(bottomItemSelectedListener);
        updateBottomNavigationBadgeIfNeeded();
    }

    private void updateBottomNavigationBadgeIfNeeded() {
        if (bottomNavigationView == null) {
            return;
        } else if (bottomNavigationView.getMenu().findItem(R.id.bottom_navigation_inbox) == null) {
            return;
        }
        if (bottomNavigationBadgeLoader != null) {
            bottomNavigationBadgeLoader.dispose();
        }
        bottomNavigationBadgeLoader = Observable.fromCallable(
                        () -> DBReader.getTotalEpisodeCount(new FeedItemFilter(FeedItemFilter.NEW)))
                .subscribeOn(Schedulers.computation())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(result -> {
                    BadgeDrawable badge = bottomNavigationView.getOrCreateBadge(R.id.bottom_navigation_inbox);
                    badge.setVisible(result > 0);
                    badge.setNumber(result);
                }, error -> Log.e(TAG, Log.getStackTraceString(error)));
    }

    private final NavigationBarView.OnItemSelectedListener bottomItemSelectedListener = item -> {
        onItemSelected(item.getItemId());
        return true;
    };

    public void updateSelectedItem(String tag) {
        int bottomSelectedItem = NavigationNames.getBottomNavigationItemId(tag);
        if (bottomNavigationView.getMenu().findItem(bottomSelectedItem) == null) {
            bottomSelectedItem = R.id.bottom_navigation_subscriptions;
        }
        bottomNavigationView.setOnItemSelectedListener(null);
        bottomNavigationView.setSelectedItemId(bottomSelectedItem);
        bottomNavigationView.setOnItemSelectedListener(bottomItemSelectedListener);
    }

    public void onItemSelected(@IdRes int itemId) {
    }

    public void hide() {
        bottomNavigationView.setVisibility(View.GONE);
    }

    public void onCreateView() {
        EventBus.getDefault().register(this);
    }

    public void onDestroyView() {
        EventBus.getDefault().unregister(this);
        if (bottomNavigationBadgeLoader != null) {
            bottomNavigationBadgeLoader.dispose();
            bottomNavigationBadgeLoader = null;
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onUnreadItemsChanged(FeedItemEvent event) {
        if (event.unreadStatusChanged) {
            updateBottomNavigationBadgeIfNeeded();
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onFeedListChanged(FeedListUpdateEvent event) {
        updateBottomNavigationBadgeIfNeeded();
    }
}
