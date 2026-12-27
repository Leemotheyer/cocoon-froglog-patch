package rip.moth.cocoonshell.froglog;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Manage the Froglog smart folders that appear in Cocoon's own folder list. */
public class FroglogSmartFoldersActivity extends FroglogActivity {
    public static final String EXTRA_PICK = "froglog_pick";

    private LinearLayout content;
    private TextView status;
    private long editingId;
    private String selectedMode = FroglogSmartFolderFilter.UP_NEXT;
    private FroglogLists.Summary selectedList;
    private EditText nameField;
    private LinearLayout listChooser;
    private List<FroglogLists.Summary> myLists = new ArrayList<FroglogLists.Summary>();
    private List<FroglogLists.Summary> publicLists = new ArrayList<FroglogLists.Summary>();
    private long wantedListId;
    private String wantedListOwner = "";
    private int generation;
    private boolean pickMode;
    private boolean keepSelection;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        FroglogTheme.page(scroll);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(24));
        root.addView(FroglogTheme.section(this, "Froglog"));
        root.addView(FroglogTheme.title(this, "Smart folders"));
        TextView note = FroglogTheme.text(this,
                "These folders appear in Cocoon's folder list and fill from your Froglog library. Matching is read-only: it uses your mappings and only suggests titles that match exactly.",
                13, false);
        note.setTextColor(FroglogTheme.MUTED);
        note.setPadding(0, dp(4), 0, dp(8));
        root.addView(note);
        status = FroglogTheme.text(this, "", 13, false);
        status.setTextColor(FroglogTheme.MUTED);
        root.addView(status);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        root.addView(content);
        scroll.addView(root);
        setContentView(scroll);
        FroglogTheme.paintSystemBars(this);
        pickMode = getIntent() != null && getIntent().getBooleanExtra(EXTRA_PICK, false);
        if (!FroglogStore.signedIn(this)) {
            showFolders();
            return;
        }
        FroglogSmartFolder.refreshSoon(this);
        if (pickMode) {
            edit(null);
        } else {
            showFolders();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (nameField == null) {
            showFolders();
        }
    }

    private void showFolders() {
        editingId = 0;
        selectedList = null;
        nameField = null;
        content.removeAllViews();
        if (!FroglogStore.signedIn(this)) {
            status.setText("Sign in to Froglog from the pod first.");
            return;
        }
        List<FroglogSmartFolder.FolderRow> rows = FroglogSmartFolder.folders(this);
        status.setText(rows.isEmpty() ? "No Froglog smart folders yet." : rows.size()
                + (rows.size() == 1 ? " folder" : " folders") + " in Cocoon");
        for (int i = 0; i < rows.size(); i++) {
            final FroglogSmartFolder.FolderRow row = rows.get(i);
            content.addView(FroglogCards.gameRow(this, row.name, row.modeLabel(), null,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            edit(row);
                        }
                    }));
        }
        content.addView(gap(12));
        content.addView(FroglogTheme.button(this, "New smart folder", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                edit(null);
            }
        }));
        TextView hint = FroglogTheme.muted(this,
                "Up Next, In progress, Completed and Dropped fill from Froglog. A Froglog list folder fills with the games on one of your lists (or a public list).",
                12);
        hint.setPadding(0, dp(12), 0, 0);
        content.addView(hint);
    }

    private void edit(final FroglogSmartFolder.FolderRow row) {
        editingId = row == null ? 0L : row.id;
        if (!keepSelection) {
            selectedMode = row == null ? FroglogSmartFolderFilter.UP_NEXT : FroglogSmartFolder.mode(row.query);
            selectedList = null;
        }
        nameField = null;
        content.removeAllViews();
        content.addView(FroglogTheme.section(this, row == null ? "New smart folder" : "Edit smart folder"));
        nameField = FroglogTheme.field(this, "Folder name");
        if (row != null) {
            nameField.setText(row.name);
        } else {
            nameField.setText(FroglogSmartFolder.defaultName(FroglogSmartFolder.queryForMode(selectedMode)));
        }
        content.addView(nameField);
        content.addView(gap(12));
        content.addView(FroglogTheme.muted(this, "What should this folder show?", 13));
        content.addView(gap(8));
        content.addView(modeChips());
        content.addView(gap(12));
        listChooser = new LinearLayout(this);
        listChooser.setOrientation(LinearLayout.VERTICAL);
        content.addView(listChooser);
        if (FroglogSmartFolderFilter.LIST.equals(selectedMode)) {
            showListChooser(row == null ? "" : FroglogSmartFolder.listOwner(row.query),
                    row == null ? 0L : FroglogSmartFolder.listId(row.query));
            loadLists();
        }
        content.addView(gap(14));
        content.addView(FroglogTheme.button(this,
                pickMode ? "Use this folder" : (row == null ? "Create folder" : "Save folder"),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        save();
                    }
                }));
        if (row != null) {
            content.addView(gap(8));
            content.addView(FroglogTheme.secondary(this, "Delete folder", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    delete(row);
                }
            }));
        }
        content.addView(gap(8));
        content.addView(FroglogTheme.secondary(this, "Cancel", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showFolders();
            }
        }));
    }

    private View modeChips() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        String[] modes = {
                FroglogSmartFolderFilter.UP_NEXT,
                FroglogSmartFolderFilter.IN_PROGRESS,
                FroglogSmartFolderFilter.COMPLETED,
                FroglogSmartFolderFilter.DROPPED,
                FroglogSmartFolderFilter.LIST
        };
        LinearLayout current = null;
        for (int i = 0; i < modes.length; i++) {
            final String mode = modes[i];
            if (i % 2 == 0) {
                current = new LinearLayout(this);
                current.setOrientation(LinearLayout.HORIZONTAL);
                row.addView(current);
            }
            String label = FroglogSmartFolderFilter.LIST.equals(mode) ? "Froglog list" : label(mode);
            TextView chip = FroglogTheme.chip(this, label, mode.equals(selectedMode));
            chip.setPadding(dp(12), dp(7), dp(12), dp(7));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.rightMargin = dp(6);
            params.bottomMargin = dp(6);
            chip.setLayoutParams(params);
            FroglogTheme.row(chip, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selectedMode = mode;
                    String currentName = nameField == null ? "" : nameField.getText().toString().trim();
                    boolean wasDefault = currentName.isEmpty()
                            || currentName.equals("Froglog Up Next")
                            || currentName.equals("Froglog In progress")
                            || currentName.equals("Froglog Completed")
                            || currentName.equals("Froglog Dropped")
                            || currentName.equals("Froglog list");
                    editModeOnly();
                    if (wasDefault && nameField != null) {
                        nameField.setText(FroglogSmartFolder.defaultName(FroglogSmartFolder.queryForMode(mode)));
                    }
                }
            });
            current.addView(chip);
        }
        return row;
    }

    private void editModeOnly() {
        // Re-render the editor while keeping the chosen mode/list and any typed name.
        String name = nameField == null ? "" : nameField.getText().toString();
        FroglogSmartFolder.FolderRow row = null;
        if (editingId > 0) {
            row = new FroglogSmartFolder.FolderRow(editingId, name, currentQuery());
        }
        keepSelection = true;
        edit(row);
        keepSelection = false;
        if (nameField != null && !name.trim().isEmpty()) {
            nameField.setText(name);
        }
    }

    private String currentQuery() {
        if (FroglogSmartFolderFilter.LIST.equals(selectedMode)) {
            if (selectedList != null) {
                return FroglogSmartFolder.queryForList(selectedList.id, selectedList.name, selectedList.owner);
            }
            return FroglogSmartFolder.queryForList(0L, "", "");
        }
        return FroglogSmartFolder.queryForMode(selectedMode);
    }

    private void showListChooser(String owner, long id) {
        listChooser.removeAllViews();
        listChooser.addView(FroglogTheme.muted(this, "Loading lists…", 13));
        selectedList = null;
        wantedListId = id;
        wantedListOwner = owner == null ? "" : owner;
    }

    private void loadLists() {
        final int ticket = ++generation;
        if (!FroglogStore.signedIn(this)) {
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String token = FroglogStore.token(FroglogSmartFoldersActivity.this);
                final String self = FroglogStore.username(FroglogSmartFoldersActivity.this);
                String mine = FroglogSmartFolder.cachedMyLists(FroglogSmartFoldersActivity.this);
                String pub = FroglogSmartFolder.cachedPublicLists(FroglogSmartFoldersActivity.this);
                try {
                    mine = FroglogClient.myListsJson(token);
                    pub = FroglogClient.publicListsJson(token);
                    FroglogSmartFolder.storeLists(FroglogSmartFoldersActivity.this, mine, pub, self);
                } catch (Exception ignored) {
                    // Offline uses the cache.
                }
                final List<FroglogLists.Summary> own = FroglogLists.parseSummaries(mine);
                final List<FroglogLists.Summary> others = FroglogLists.parseSummaries(pub);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (ticket != generation || isFinishing() || !FroglogSmartFolderFilter.LIST.equals(selectedMode)) {
                            return;
                        }
                        myLists = own;
                        publicLists = others;
                        paintLists(self);
                    }
                });
            }
        }, "froglog-smart-lists").start();
    }

    private void paintLists(String self) {
        if (selectedList == null && wantedListId > 0) {
            for (int i = 0; i < myLists.size(); i++) {
                FroglogLists.Summary candidate = myLists.get(i);
                if (candidate.id == wantedListId && (wantedListOwner.isEmpty()
                        || candidate.owner.equalsIgnoreCase(wantedListOwner))) {
                    selectedList = candidate;
                    break;
                }
            }
            if (selectedList == null) {
                for (int i = 0; i < publicLists.size(); i++) {
                    FroglogLists.Summary candidate = publicLists.get(i);
                    if (candidate.id == wantedListId && (wantedListOwner.isEmpty()
                            || candidate.owner.equalsIgnoreCase(wantedListOwner))) {
                        selectedList = candidate;
                        break;
                    }
                }
            }
        }
        listChooser.removeAllViews();
        if (myLists.isEmpty() && publicLists.isEmpty()) {
            listChooser.addView(FroglogTheme.muted(this,
                    "No lists found. Create one in Froglog, or check your connection.", 13));
            return;
        }
        if (!myLists.isEmpty()) {
            listChooser.addView(FroglogTheme.muted(this, "My lists", 13));
            for (int i = 0; i < myLists.size(); i++) {
                addListRow(myLists.get(i), self);
            }
        }
        if (!publicLists.isEmpty()) {
            listChooser.addView(gap(8));
            listChooser.addView(FroglogTheme.muted(this, "Public lists", 13));
            for (int i = 0; i < publicLists.size(); i++) {
                addListRow(publicLists.get(i), self);
            }
        }
    }

    private void addListRow(final FroglogLists.Summary list, String self) {
        boolean selected = selectedList != null && selectedList.id == list.id
                && selectedList.owner.equalsIgnoreCase(list.owner);
        TextView label = FroglogTheme.text(this, (selected ? "✓ " : "") + list.name + " · " + list.meta(self), 14, selected);
        label.setTextColor(selected ? FroglogTheme.ACCENT : FroglogTheme.INK);
        label.setPadding(dp(10), dp(8), dp(10), dp(8));
        label.setBackground(FroglogTheme.rounded(selected ? FroglogTheme.FIELD : 0x00000000, dp(10)));
        FroglogTheme.row(label, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selectedList = list;
                if (nameField != null) {
                    String current = nameField.getText().toString().trim();
                    if (current.isEmpty() || current.startsWith("Froglog ") || current.equals("Froglog list")) {
                        nameField.setText(list.name);
                    }
                }
                paintLists(FroglogStore.username(FroglogSmartFoldersActivity.this));
            }
        });
        listChooser.addView(label);
    }

    private void save() {
        final String name = nameField == null ? "" : nameField.getText().toString().trim();
        if (!pickMode && name.isEmpty()) {
            status.setText("Give the folder a name.");
            return;
        }
        if (FroglogSmartFolderFilter.LIST.equals(selectedMode) && selectedList == null) {
            status.setText("Choose a Froglog list first.");
            return;
        }
        final String query = currentQuery();
        final long id = editingId;
        if (pickMode) {
            if (FroglogSmartFolderFilter.LIST.equals(selectedMode)) {
                status.setText("Loading list…");
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            FroglogSmartFolder.fetchListDetail(FroglogSmartFoldersActivity.this, query);
                        } catch (Exception ignored) {
                            // The folder still works from the cached list when offline.
                        }
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                FroglogSmartFolder.applyToCocoon(query);
                                finish();
                            }
                        });
                    }
                }, "froglog-smart-pick-list").start();
            } else {
                FroglogSmartFolder.applyToCocoon(query);
                finish();
            }
            return;
        }
        status.setText("Saving folder…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (FroglogSmartFolderFilter.LIST.equals(selectedMode)) {
                        FroglogSmartFolder.fetchListDetail(FroglogSmartFoldersActivity.this, query);
                    }
                    if (id > 0) {
                        FroglogSmartFolder.updateFolder(FroglogSmartFoldersActivity.this, id, name, query);
                    } else {
                        FroglogSmartFolder.createFolder(FroglogSmartFoldersActivity.this, name, query);
                    }
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing()) {
                                return;
                            }
                            status.setText("Saved. Open Cocoon's folder list to see it.");
                            showFolders();
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            status.setText(e.getMessage() == null ? "Could not save the folder" : e.getMessage());
                        }
                    });
                }
            }
        }, "froglog-smart-save").start();
    }

    private void delete(final FroglogSmartFolder.FolderRow row) {
        status.setText("Deleting folder…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    FroglogSmartFolder.deleteFolder(FroglogSmartFoldersActivity.this, row.id);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (!isFinishing()) {
                                showFolders();
                            }
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            status.setText(e.getMessage() == null ? "Could not delete the folder" : e.getMessage());
                        }
                    });
                }
            }
        }, "froglog-smart-delete").start();
    }

    private String label(String mode) {
        return FroglogSmartFolder.modeLabel(FroglogSmartFolder.queryForMode(mode));
    }

    private View gap(int value) {
        View view = new View(this);
        view.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(value)));
        return view;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
