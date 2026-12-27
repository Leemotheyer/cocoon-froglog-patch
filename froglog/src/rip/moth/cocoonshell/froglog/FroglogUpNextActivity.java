package rip.moth.cocoonshell.froglog;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Up Next (Froglog wishlist), with a move-to-Games flow that leaves the item in Games. */
public class FroglogUpNextActivity extends FroglogActivity {
    private LinearLayout list;
    private TextView status;
    private List<FroglogWishlist.Item> items = new ArrayList<FroglogWishlist.Item>();
    private int generation;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        FroglogTheme.page(scroll);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(24));
        root.addView(FroglogTheme.section(this, "Froglog"));
        root.addView(FroglogTheme.title(this, "Up Next"));
        TextView note = FroglogTheme.text(this,
                "Games you want to play. Tap one to move it into Games; later sessions will log to it.", 13, false);
        note.setTextColor(FroglogTheme.MUTED);
        note.setPadding(0, dp(4), 0, dp(8));
        root.addView(note);
        status = FroglogTheme.text(this, "", 13, false);
        status.setTextColor(FroglogTheme.MUTED);
        root.addView(status);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list);
        scroll.addView(root);
        setContentView(scroll);
        FroglogTheme.paintSystemBars(this);
        load();
    }

    private void load() {
        final int ticket = ++generation;
        list.removeAllViews();
        if (!FroglogStore.signedIn(this)) {
            status.setText("Sign in to Froglog from the pod first.");
            return;
        }
        status.setText("Loading Up Next…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final FroglogClient.WishlistResult loaded = FroglogClient.wishlist(FroglogStore.token(FroglogUpNextActivity.this));
                if (loaded.error == null) {
                    FroglogStore.rememberWishlist(FroglogUpNextActivity.this, loaded.raw);
                } else if (!"Sign in to Froglog again".equals(loaded.error)) {
                    final List<FroglogWishlist.Item> cached =
                            FroglogWishlist.parse(FroglogStore.cachedWishlist(FroglogUpNextActivity.this));
                    if (!cached.isEmpty()) {
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                if (ticket != generation || isFinishing()) {
                                    return;
                                }
                                items = cached;
                                status.setText("Offline · showing the last Up Next saved on this device");
                                showItems();
                            }
                        });
                        return;
                    }
                }
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (ticket != generation || isFinishing()) {
                            return;
                        }
                        if (loaded.error != null) {
                            status.setText(loaded.error);
                            return;
                        }
                        items = loaded.items;
                        status.setText(items.isEmpty() ? "Up Next is empty." : items.size() + " waiting to play");
                        showItems();
                    }
                });
            }
        }, "froglog-up-next").start();
    }

    private void showItems() {
        list.removeAllViews();
        for (int i = 0; i < items.size(); i++) {
            final FroglogWishlist.Item item = items.get(i);
            View row = FroglogCards.gameRow(this, item.title, item.meta, item.coverUrl,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            confirm(item);
                        }
                    });
            list.addView(row);
        }
    }

    private void confirm(final FroglogWishlist.Item item) {
        FroglogCards.Detail detail = FroglogCards.Detail.of(item.asGame());
        detail.note = "Move " + item.title + " into Games? It leaves Up Next and you can log sessions to it.";
        FroglogCards.confirm(this, detail,
                new FroglogCards.Action("Move to Games", new Runnable() {
                    @Override
                    public void run() {
                        move(item);
                    }
                }),
                new FroglogCards.Action("Remove from Up Next", new Runnable() {
                    @Override
                    public void run() {
                        remove(item);
                    }
                }));
    }

    private void move(final FroglogWishlist.Item item) {
        status.setText("Moving " + item.title + " to Games…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final FroglogClient.MovedGame moved = FroglogClient.moveWishlistToGames(
                        FroglogStore.token(FroglogUpNextActivity.this), item.id);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing()) {
                            return;
                        }
                        if (moved.error != null) {
                            status.setText(moved.error);
                            return;
                        }
                        android.widget.Toast.makeText(FroglogUpNextActivity.this,
                                item.title + " is in Games", android.widget.Toast.LENGTH_SHORT).show();
                        FroglogSmartFolder.invalidate(FroglogUpNextActivity.this);
                        FroglogWidgetTheme.refresh(FroglogUpNextActivity.this);
                        load();
                    }
                });
            }
        }, "froglog-up-next-move").start();
    }

    private void remove(final FroglogWishlist.Item item) {
        status.setText("Removing " + item.title + "…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String error = FroglogClient.deleteWishlist(
                        FroglogStore.token(FroglogUpNextActivity.this), item.id);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing()) {
                            return;
                        }
                        if (error != null) {
                            status.setText(error);
                            return;
                        }
                        FroglogSmartFolder.invalidate(FroglogUpNextActivity.this);
                        load();
                    }
                });
            }
        }, "froglog-up-next-remove").start();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
