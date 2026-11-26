package com.custom.watchnotes.companion;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Companion phone UI for Watch Notes: paste/add, edit, delete notes and keep
 * the local HTTP server active for Xiaomi Watch S5 sync.
 */
public class MainActivity extends Activity {
    private static final int REQ_NOTIF = 101;

    private TextView statusTitleView;
    private TextView statusSubView;
    private Button serverToggleBtn;
    private LinearLayout batteryCard;

    private EditText titleInput;
    private EditText tagInput;
    private EditText bodyInput;

    private LinearLayout undoBar;
    private TextView undoLabel;
    private NoteStore.Note lastDeletedNote;
    private int lastDeletedIndex = -1;

    private TextView listHeaderView;
    private Button sortBtn;
    private Button clearAllBtn;
    private EditText searchInput;
    private Button clearSearchBtn;
    private HorizontalScrollView tagFilterScroll;
    private LinearLayout tagFilterRow;
    private LinearLayout notesContainer;

    private String searchQuery = "";
    private String selectedTag = "";

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            updateServerBanner();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        requestNotificationPermissionIfNeeded();
        NotesServerService.ensureStarted(this);
        handleIncomingIntent(getIntent());
        refreshNotesList();
        updateServerBanner();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        IntentFilter filter = new IntentFilter(NotesServerService.ACTION_STATE_CHANGED);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(stateReceiver, filter);
        }
        NotesServerService.ensureStarted(this);
        refreshNotesList();
        updateServerBanner();
        updateBatteryBanner();
    }

    @Override
    protected void onPause() {
        try {
            unregisterReceiver(stateReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        super.onPause();
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
            }
        }
    }

    private void handleIncomingIntent(Intent intent) {
        if (intent == null) return;
        if (!Intent.ACTION_SEND.equals(intent.getAction())) return;
        if (!"text/plain".equals(intent.getType())) return;

        String sharedText = intent.getStringExtra(Intent.EXTRA_TEXT);
        String sharedSubject = intent.getStringExtra(Intent.EXTRA_SUBJECT);
        if (sharedSubject != null && !sharedSubject.trim().isEmpty()) {
            titleInput.setText(sharedSubject.trim());
        }
        if (sharedText != null && !sharedText.trim().isEmpty()) {
            bodyInput.setText(sharedText);
            Toast.makeText(this, "Shared text loaded — tap Add Note", Toast.LENGTH_SHORT).show();
        }
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF0D1117);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(18), dp(16), dp(28));
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Title header
        TextView appTitle = new TextView(this);
        appTitle.setText("Watch Notes");
        appTitle.setTextColor(0xFFFFFFFF);
        appTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        appTitle.setTypeface(null, Typeface.BOLD);
        root.addView(appTitle);

        TextView appSub = new TextView(this);
        appSub.setText("Xiaomi Watch S5 Companion");
        appSub.setTextColor(0xFF8B949E);
        appSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        appSub.setPadding(0, dp(2), 0, dp(14));
        root.addView(appSub);

        // Server status card
        LinearLayout serverCard = makeCard(0xFF161B22, 0xFF30363D);
        serverCard.setOrientation(LinearLayout.HORIZONTAL);
        serverCard.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(serverCard, marginBottom(dp(14)));

        LinearLayout statusTextCol = new LinearLayout(this);
        statusTextCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        serverCard.addView(statusTextCol, colLp);

        statusTitleView = new TextView(this);
        statusTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        statusTitleView.setTypeface(null, Typeface.BOLD);
        statusTextCol.addView(statusTitleView);

        statusSubView = new TextView(this);
        statusSubView.setTextColor(0xFF8B949E);
        statusSubView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        statusSubView.setPadding(0, dp(2), 0, 0);
        statusTextCol.addView(statusSubView);

        Button testBtn = makePillButton("Test", 0xFF21262D, 0xFF4FC3F7);
        testBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                runServerSelfTest();
            }
        });
        LinearLayout.LayoutParams testLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        testLp.setMarginEnd(dp(6));
        serverCard.addView(testBtn, testLp);

        serverToggleBtn = makePillButton("Restart", 0xFF21262D, 0xFFE6EDF3);
        serverToggleBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (NotesServerService.isRunning()) {
                    Intent stop = new Intent(MainActivity.this, NotesServerService.class);
                    stop.setAction(NotesServerService.ACTION_STOP);
                    startService(stop);
                } else {
                    NotesServerService.ensureStarted(MainActivity.this);
                }
            }
        });
        serverCard.addView(serverToggleBtn);

        // Battery optimization warning card (fixes HyperOS killing sync away from home)
        batteryCard = makeCard(0xFF2B2111, 0xFFD29922);
        batteryCard.setOrientation(LinearLayout.HORIZONTAL);
        batteryCard.setGravity(Gravity.CENTER_VERTICAL);
        batteryCard.setVisibility(View.GONE);
        root.addView(batteryCard, marginBottom(dp(14)));

        TextView batteryText = new TextView(this);
        batteryText.setText("Battery optimization ON — HyperOS may stop sync in background (Error 7).");
        batteryText.setTextColor(0xFFF0C674);
        batteryText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams batTextLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        batTextLp.setMarginEnd(dp(8));
        batteryCard.addView(batteryText, batTextLp);

        Button allowBgBtn = makePillButton("Allow", 0xFFD29922, 0xFF0D1117);
        allowBgBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                requestIgnoreBatteryOptimizations();
            }
        });
        batteryCard.addView(allowBgBtn);

        // Compose / Paste card
        LinearLayout composeCard = makeCard(0xFF161B22, 0xFF30363D);
        composeCard.setOrientation(LinearLayout.VERTICAL);
        root.addView(composeCard, marginBottom(dp(14)));

        TextView composeLabel = new TextView(this);
        composeLabel.setText("New Note");
        composeLabel.setTextColor(0xFF4FC3F7);
        composeLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        composeLabel.setTypeface(null, Typeface.BOLD);
        composeLabel.setPadding(0, 0, 0, dp(2));
        composeCard.addView(composeLabel);

        TextView composeHint = new TextView(this);
        composeHint.setText("Folosește «Secțiuni» ca să alegi exact titlurile vizibile pe ceas");
        composeHint.setTextColor(0xFF8B949E);
        composeHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        composeHint.setPadding(0, 0, 0, dp(8));
        composeCard.addView(composeHint);

        titleInput = makeInput("Title (optional — auto-fills from first line)", false);
        composeCard.addView(titleInput, marginBottom(dp(8)));

        tagInput = makeInput("Categorie / etichetă (opțional, ex: Istorie)", false);
        composeCard.addView(tagInput, marginBottom(dp(8)));

        bodyInput = makeInput("Paste or type note text here...", true);
        composeCard.addView(bodyInput, marginBottom(dp(10)));

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        composeCard.addView(btnRow);

        Button pasteBtn = makePillButton("Paste", 0xFF21262D, 0xFF4FC3F7);
        pasteBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pasteFromClipboard();
            }
        });
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f);
        btnLp.setMarginEnd(dp(6));
        btnRow.addView(pasteBtn, btnLp);

        Button secBtn = makePillButton("Secțiuni", 0xFF1E3A5F, 0xFFE6EDF3);
        secBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSectionPickerForInput(bodyInput, titleInput.getText().toString(), null);
            }
        });
        LinearLayout.LayoutParams secLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        secLp.setMarginEnd(dp(6));
        btnRow.addView(secBtn, secLp);

        Button clearInputBtn = makePillButton("Clear", 0xFF21262D, 0xFF8B949E);
        clearInputBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                titleInput.setText("");
                tagInput.setText("");
                bodyInput.setText("");
            }
        });
        LinearLayout.LayoutParams clearLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.8f);
        clearLp.setMarginEnd(dp(6));
        btnRow.addView(clearInputBtn, clearLp);

        Button addBtn = makePillButton("Add Note", 0xFF1F6FEB, 0xFFFFFFFF);
        addBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveNewNote();
            }
        });
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.15f);
        btnRow.addView(addBtn, addLp);

        // Undo delete bar (hidden by default)
        undoBar = makeCard(0xFF1C2333, 0xFF388BFD);
        undoBar.setOrientation(LinearLayout.HORIZONTAL);
        undoBar.setGravity(Gravity.CENTER_VERTICAL);
        undoBar.setVisibility(View.GONE);
        root.addView(undoBar, marginBottom(dp(12)));

        undoLabel = new TextView(this);
        undoLabel.setTextColor(0xFFE6EDF3);
        undoLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        undoBar.addView(undoLabel, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button undoBtn = makePillButton("Undo", 0xFF388BFD, 0xFFFFFFFF);
        undoBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (lastDeletedNote != null) {
                    NoteStore.restoreNote(MainActivity.this, lastDeletedNote, lastDeletedIndex);
                    lastDeletedNote = null;
                    undoBar.setVisibility(View.GONE);
                    refreshNotesList();
                }
            }
        });
        undoBar.addView(undoBtn);

        // Notes section header
        LinearLayout listHeaderRow = new LinearLayout(this);
        listHeaderRow.setOrientation(LinearLayout.HORIZONTAL);
        listHeaderRow.setGravity(Gravity.CENTER_VERTICAL);
        listHeaderRow.setPadding(dp(2), 0, dp(2), dp(8));
        root.addView(listHeaderRow);

        listHeaderView = new TextView(this);
        listHeaderView.setTextColor(0xFFE6EDF3);
        listHeaderView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        listHeaderView.setTypeface(null, Typeface.BOLD);
        listHeaderRow.addView(listHeaderView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        sortBtn = makePillButton("Ordine", 0xFF21262D, 0xFF4FC3F7);
        sortBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSortDialog();
            }
        });
        LinearLayout.LayoutParams sortLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sortLp.setMarginEnd(dp(6));
        listHeaderRow.addView(sortBtn, sortLp);

        clearAllBtn = makePillButton("Delete All", 0xFF2D1619, 0xFFFF7B72);
        clearAllBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmClearAll();
            }
        });
        listHeaderRow.addView(clearAllBtn);

        // Search input row
        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(searchRow, marginBottom(dp(8)));

        searchInput = makeInput("Caută după titlu, text sau categorie...", false);
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s == null ? "" : s.toString().trim();
                clearSearchBtn.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
                refreshNotesList();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });
        LinearLayout.LayoutParams srchLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        searchRow.addView(searchInput, srchLp);

        clearSearchBtn = makePillButton("✕", 0xFF21262D, 0xFF8B949E);
        clearSearchBtn.setVisibility(View.GONE);
        clearSearchBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                searchInput.setText("");
            }
        });
        LinearLayout.LayoutParams clrSrchLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clrSrchLp.setMarginStart(dp(6));
        searchRow.addView(clearSearchBtn, clrSrchLp);

        // Category / tag filter chips row
        tagFilterScroll = new HorizontalScrollView(this);
        tagFilterScroll.setHorizontalScrollBarEnabled(false);
        tagFilterScroll.setVisibility(View.GONE);
        tagFilterRow = new LinearLayout(this);
        tagFilterRow.setOrientation(LinearLayout.HORIZONTAL);
        tagFilterScroll.addView(tagFilterRow, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(tagFilterScroll, marginBottom(dp(10)));

        // Notes list container
        notesContainer = new LinearLayout(this);
        notesContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(notesContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(scroll);
    }

    private void pasteFromClipboard() {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm == null || !cm.hasPrimaryClip()) {
            Toast.makeText(this, "Clipboard is empty", Toast.LENGTH_SHORT).show();
            return;
        }
        ClipData clip = cm.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) {
            Toast.makeText(this, "Clipboard is empty", Toast.LENGTH_SHORT).show();
            return;
        }
        CharSequence clipText = clip.getItemAt(0).coerceToText(this);
        if (clipText == null || clipText.length() == 0) {
            Toast.makeText(this, "No text in clipboard", Toast.LENGTH_SHORT).show();
            return;
        }
        String pasted = clipText.toString();
        String existing = bodyInput.getText().toString();
        if (existing.trim().isEmpty()) {
            bodyInput.setText(pasted);
        } else {
            bodyInput.setText(existing + "\n" + pasted);
        }
        bodyInput.setSelection(bodyInput.getText().length());
        Toast.makeText(this, "Pasted from clipboard", Toast.LENGTH_SHORT).show();
    }

    private void saveNewNote() {
        String title = titleInput.getText().toString();
        String tag = tagInput.getText().toString();
        String body = bodyInput.getText().toString();
        if (title.trim().isEmpty() && body.trim().isEmpty()) {
            Toast.makeText(this, "Enter or paste some text first", Toast.LENGTH_SHORT).show();
            return;
        }
        NoteStore.addNote(this, title, body, tag);
        titleInput.setText("");
        tagInput.setText("");
        bodyInput.setText("");
        lastDeletedNote = null;
        undoBar.setVisibility(View.GONE);
        refreshNotesList();
        NotesServerService.ensureStarted(this);
        Toast.makeText(this, "Added — tap Sync Notes on your watch", Toast.LENGTH_SHORT).show();
    }

    private void rebuildTagFilterChips(List<NoteStore.Note> allNotes) {
        List<String> tags = NoteStore.getAllTags(allNotes);
        if (!selectedTag.isEmpty()) {
            boolean stillExists = false;
            for (String t : tags) {
                if (t.equalsIgnoreCase(selectedTag)) {
                    selectedTag = t;
                    stillExists = true;
                    break;
                }
            }
            if (!stillExists) {
                selectedTag = "";
            }
        }

        tagFilterRow.removeAllViews();
        if (tags.isEmpty()) {
            tagFilterScroll.setVisibility(View.GONE);
            return;
        }
        tagFilterScroll.setVisibility(View.VISIBLE);

        addTagChip("Toate", "");
        for (String tag : tags) {
            addTagChip("#" + tag, tag);
        }
    }

    private void addTagChip(String label, final String tagValue) {
        boolean active = tagValue.equalsIgnoreCase(selectedTag);
        Button chip = makePillButton(
                label,
                active ? 0xFF1F6FEB : 0xFF21262D,
                active ? 0xFFFFFFFF : 0xFFB0BEC5);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        chip.setPadding(dp(11), dp(6), dp(11), dp(6));
        chip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selectedTag = tagValue;
                refreshNotesList();
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(6));
        tagFilterRow.addView(chip, lp);
    }

    private void refreshNotesList() {
        List<NoteStore.Note> allNotes = NoteStore.getNotes(this);
        rebuildTagFilterChips(allNotes);

        String qLower = searchQuery.toLowerCase(Locale.getDefault());
        List<NoteStore.Note> filtered = new ArrayList<>();
        for (NoteStore.Note n : allNotes) {
            if (!selectedTag.isEmpty() && !n.tag.equalsIgnoreCase(selectedTag)) {
                continue;
            }
            if (!qLower.isEmpty()) {
                boolean matchTitle = n.title.toLowerCase(Locale.getDefault()).contains(qLower);
                boolean matchBody = n.body.toLowerCase(Locale.getDefault()).contains(qLower);
                boolean matchTag = n.tag.toLowerCase(Locale.getDefault()).contains(qLower);
                if (!matchTitle && !matchBody && !matchTag) {
                    continue;
                }
            }
            filtered.add(n);
        }

        boolean isFiltered = !qLower.isEmpty() || !selectedTag.isEmpty();
        listHeaderView.setText(isFiltered
                ? ("Saved Notes (" + filtered.size() + " / " + allNotes.size() + ")")
                : ("Saved Notes (" + allNotes.size() + ")"));
        sortBtn.setVisibility(allNotes.size() > 1 ? View.VISIBLE : View.GONE);
        clearAllBtn.setVisibility(allNotes.isEmpty() ? View.GONE : View.VISIBLE);
        notesContainer.removeAllViews();

        if (filtered.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(allNotes.isEmpty()
                    ? "No notes yet. Paste or type text above to add one."
                    : "Nicio notiță găsită pentru filtrul curent.");
            empty.setTextColor(0xFF8B949E);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            empty.setPadding(dp(8), dp(20), dp(8), dp(20));
            empty.setGravity(Gravity.CENTER);
            notesContainer.addView(empty);
            return;
        }

        boolean canManualReorder = !isFiltered && filtered.size() > 1;
        for (int idxPos = 0; idxPos < filtered.size(); idxPos++) {
            final int pos = idxPos;
            final NoteStore.Note note = filtered.get(idxPos);
            LinearLayout card = makeCard(0xFF161B22, 0xFF30363D);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showEditDialog(note);
                }
            });

            LinearLayout titleRow = new LinearLayout(this);
            titleRow.setOrientation(LinearLayout.HORIZONTAL);
            titleRow.setGravity(Gravity.CENTER_VERTICAL);
            card.addView(titleRow);

            TextView titleView = new TextView(this);
            titleView.setText(canManualReorder ? ((pos + 1) + ". " + note.title) : note.title);
            titleView.setTextColor(0xFFFFFFFF);
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            titleView.setTypeface(null, Typeface.BOLD);
            titleView.setSingleLine(true);
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            titleRow.addView(titleView, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (!note.tag.isEmpty()) {
                TextView tagBadge = new TextView(this);
                tagBadge.setText("#" + note.tag);
                tagBadge.setTextColor(0xFF58A6FF);
                tagBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                tagBadge.setTypeface(null, Typeface.BOLD);
                tagBadge.setPadding(dp(8), dp(2), dp(8), dp(2));
                GradientDrawable tagBg = new GradientDrawable();
                tagBg.setColor(0xFF162B44);
                tagBg.setCornerRadius(dp(6));
                tagBadge.setBackground(tagBg);
                LinearLayout.LayoutParams tagLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                tagLp.setMarginStart(dp(6));
                titleRow.addView(tagBadge, tagLp);
            }

            if (!note.body.isEmpty()) {
                TextView bodyPreview = new TextView(this);
                bodyPreview.setText(note.body);
                bodyPreview.setTextColor(0xFFB0BEC5);
                bodyPreview.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                bodyPreview.setMaxLines(3);
                bodyPreview.setEllipsize(TextUtils.TruncateAt.END);
                bodyPreview.setPadding(0, dp(4), 0, 0);
                card.addView(bodyPreview);
            }

            LinearLayout actionsRow = new LinearLayout(this);
            actionsRow.setOrientation(LinearLayout.HORIZONTAL);
            actionsRow.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            actionsRow.setPadding(0, dp(10), 0, 0);
            card.addView(actionsRow);

            if (canManualReorder) {
                boolean canUp = pos > 0;
                boolean canDown = pos < filtered.size() - 1;

                Button upBtn = makePillButton("↑",
                        canUp ? 0xFF21262D : 0xFF12161D,
                        canUp ? 0xFFE6EDF3 : 0xFF484F58);
                upBtn.setPadding(dp(11), dp(7), dp(11), dp(7));
                upBtn.setEnabled(canUp);
                upBtn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (NoteStore.moveNote(MainActivity.this, note.id, -1)) {
                            refreshNotesList();
                        }
                    }
                });
                upBtn.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        if (NoteStore.moveNoteToTop(MainActivity.this, note.id)) {
                            refreshNotesList();
                            Toast.makeText(MainActivity.this, "Mutat pe locul 1 — dă Sync pe ceas",
                                    Toast.LENGTH_SHORT).show();
                            return true;
                        }
                        return false;
                    }
                });
                LinearLayout.LayoutParams upLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                upLp.setMarginEnd(dp(5));
                actionsRow.addView(upBtn, upLp);

                Button downBtn = makePillButton("↓",
                        canDown ? 0xFF21262D : 0xFF12161D,
                        canDown ? 0xFFE6EDF3 : 0xFF484F58);
                downBtn.setPadding(dp(11), dp(7), dp(11), dp(7));
                downBtn.setEnabled(canDown);
                downBtn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (NoteStore.moveNote(MainActivity.this, note.id, 1)) {
                            refreshNotesList();
                        }
                    }
                });
                actionsRow.addView(downBtn);

                View spacer = new View(this);
                actionsRow.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
            }

            int secCount = SectionPickerDialog.countSections(note.body);
            String secLabel = secCount > 0 ? ("Secțiuni (" + secCount + ")") : "+ Secțiuni";
            Button sectionsBtn = makePillButton(secLabel, 0xFF1E3A5F, 0xFF4FC3F7);
            sectionsBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    SectionPickerDialog.show(MainActivity.this, note.title, note.body,
                            new SectionPickerDialog.OnApplyListener() {
                                @Override
                                public void onApply(String updatedBody) {
                                    NoteStore.updateNote(MainActivity.this, note.id, note.title, updatedBody, note.tag);
                                    refreshNotesList();
                                    Toast.makeText(MainActivity.this,
                                            "Secțiuni salvate — dă Sync pe ceas",
                                            Toast.LENGTH_SHORT).show();
                                }
                            });
                }
            });
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sLp.setMarginEnd(dp(6));
            actionsRow.addView(sectionsBtn, sLp);

            Button editBtn = makePillButton("Edit", 0xFF21262D, 0xFFE6EDF3);
            editBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showEditDialog(note);
                }
            });
            LinearLayout.LayoutParams edLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            edLp.setMarginEnd(dp(6));
            actionsRow.addView(editBtn, edLp);

            Button deleteBtn = makePillButton("Delete", 0xFF2D1619, 0xFFFF7B72);
            deleteBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    int idx = NoteStore.deleteNote(MainActivity.this, note.id);
                    if (idx >= 0) {
                        lastDeletedNote = note;
                        lastDeletedIndex = idx;
                        undoLabel.setText("Deleted \"" + note.title + "\"");
                        undoBar.setVisibility(View.VISIBLE);
                    }
                    refreshNotesList();
                }
            });
            actionsRow.addView(deleteBtn);

            notesContainer.addView(card, marginBottom(dp(10)));
        }
    }

    private void showEditDialog(final NoteStore.Note note) {
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(20), dp(14), dp(20), dp(4));

        final EditText editTitle = makeInput("Title", false);
        editTitle.setText(note.title);
        container.addView(editTitle, marginBottom(dp(8)));

        final EditText editTag = makeInput("Categorie / etichetă (opțional)", false);
        editTag.setText(note.tag);
        container.addView(editTag, marginBottom(dp(8)));

        final EditText editBody = makeInput("Body", true);
        editBody.setText(note.body);

        int count = SectionPickerDialog.countSections(note.body);
        final Button pickSecBtn = makePillButton(
                count > 0 ? ("Secțiuni (" + count + ")") : "+ Alege secțiuni",
                0xFF1E3A5F, 0xFF4FC3F7);
        pickSecBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSectionPickerForInput(editBody, editTitle.getText().toString(), pickSecBtn);
            }
        });
        container.addView(pickSecBtn, marginBottom(dp(8)));
        container.addView(editBody);

        new AlertDialog.Builder(this)
                .setTitle("Edit Note")
                .setView(container)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        NoteStore.updateNote(
                                MainActivity.this,
                                note.id,
                                editTitle.getText().toString(),
                                editBody.getText().toString(),
                                editTag.getText().toString());
                        refreshNotesList();
                        Toast.makeText(MainActivity.this, "Updated — tap Sync Notes on watch",
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .setNeutralButton("Delete", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        int idx = NoteStore.deleteNote(MainActivity.this, note.id);
                        if (idx >= 0) {
                            lastDeletedNote = note;
                            lastDeletedIndex = idx;
                            undoLabel.setText("Deleted \"" + note.title + "\"");
                            undoBar.setVisibility(View.VISIBLE);
                        }
                        refreshNotesList();
                    }
                })
                .show();
    }

    private void showSortDialog() {
        final String[] labels = new String[]{
                "Alfabetic (A → Z)",
                "Alfabetic (Z → A)",
                "Cele mai noi primele",
                "Cele mai vechi primele",
                "Grupează după categorie (#)"
        };
        final int[] modes = new int[]{
                NoteStore.SORT_TITLE_ASC,
                NoteStore.SORT_TITLE_DESC,
                NoteStore.SORT_NEWEST,
                NoteStore.SORT_OLDEST,
                NoteStore.SORT_TAG_ASC
        };
        new AlertDialog.Builder(this)
                .setTitle("Ordine notițe pe ceas (sau folosește ↑ / ↓)")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        NoteStore.sortNotes(MainActivity.this, modes[which]);
                        refreshNotesList();
                        Toast.makeText(MainActivity.this,
                                "Ordine actualizată — dă Sync pe ceas",
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Anulează", null)
                .show();
    }

    private void confirmClearAll() {
        new AlertDialog.Builder(this)
                .setTitle("Delete All Notes?")
                .setMessage("This removes all saved notes from the phone server.")
                .setPositiveButton("Delete All", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        NoteStore.clearNotes(MainActivity.this);
                        lastDeletedNote = null;
                        undoBar.setVisibility(View.GONE);
                        refreshNotesList();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void updateServerBanner() {
        boolean running = NotesServerService.isRunning();
        long lastSync = NotesServerService.getLastSyncMillis();
        String err = NotesServerService.getLastError();

        if (running) {
            statusTitleView.setText("● Sync Server Active · :" + NotesServerService.PORT);
            statusTitleView.setTextColor(0xFF3FB950);
            serverToggleBtn.setText("Stop");
        } else {
            statusTitleView.setText("● Server Stopped" + (err.isEmpty() ? "" : " (" + err + ")"));
            statusTitleView.setTextColor(0xFFFF7B72);
            serverToggleBtn.setText("Start");
        }

        String ipInfo = getDeviceIpSummary();
        if (lastSync > 0L) {
            String timeStr = new SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                    .format(new Date(lastSync));
            statusSubView.setText(ipInfo + "\nLast sync: " + timeStr
                    + " (" + NotesServerService.getSyncCount() + " total)");
        } else {
            statusSubView.setText(ipInfo + "\nOpen Watch Notes on Watch S5 → tap Sync");
        }
    }

    /**
     * Resolves active device IPv4 addresses as {@code [wifiIp, cellIp]} using
     * ConnectivityManager first (to avoid IMS/MMS cellular interfaces) and
     * NetworkInterface enumeration as fallback.
     */
    private String[] resolveDeviceIps() {
        String wifiIp = null;
        String cellIp = null;
        ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        if (cm != null) {
            for (Network net : cm.getAllNetworks()) {
                NetworkCapabilities caps = cm.getNetworkCapabilities(net);
                if (caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                    continue;
                }
                LinkProperties lp = cm.getLinkProperties(net);
                if (lp == null) continue;
                for (LinkAddress la : lp.getLinkAddresses()) {
                    InetAddress addr = la.getAddress();
                    if (!(addr instanceof Inet4Address) || addr.isLoopbackAddress()) continue;
                    String host = addr.getHostAddress();
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && wifiIp == null) {
                        wifiIp = host;
                    } else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) && cellIp == null) {
                        cellIp = host;
                    }
                }
            }
        }
        if (wifiIp == null && cellIp == null) {
            try {
                for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                    if (!ni.isUp() || ni.isLoopback()) continue;
                    String name = ni.getName();
                    if (name.startsWith("tun") || name.startsWith("dummy")) continue;
                    for (InetAddress addr : Collections.list(ni.getInetAddresses())) {
                        if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                            String host = addr.getHostAddress();
                            if ((name.startsWith("wlan") || name.startsWith("ap")) && wifiIp == null) {
                                wifiIp = host;
                            } else if (cellIp == null) {
                                cellIp = host;
                            }
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return new String[]{ wifiIp, cellIp };
    }

    private String getDeviceIpSummary() {
        String[] ips = resolveDeviceIps();
        String wifiIp = ips[0];
        String cellIp = ips[1];
        if (wifiIp != null && cellIp != null) {
            return "Wi-Fi IP: " + wifiIp + "\nMobile IP: " + cellIp;
        } else if (wifiIp != null) {
            return "Wi-Fi IP: " + wifiIp;
        } else if (cellIp != null) {
            return "Mobile IP: " + cellIp;
        }
        return "IP: 127.0.0.1";
    }

    private void openSectionPickerForInput(final EditText targetBody, String noteTitle,
                                           final Button badgeButton) {
        String currentBody = targetBody.getText().toString();
        SectionPickerDialog.show(this, noteTitle, currentBody, new SectionPickerDialog.OnApplyListener() {
            @Override
            public void onApply(String updatedBody) {
                targetBody.setText(updatedBody);
                targetBody.setSelection(updatedBody.length());
                if (badgeButton != null) {
                    int c = SectionPickerDialog.countSections(updatedBody);
                    badgeButton.setText(c > 0 ? ("Secțiuni (" + c + ")") : "+ Alege secțiuni");
                }
            }
        });
    }

    private void updateBatteryBanner() {
        if (batteryCard == null) return;
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null && !pm.isIgnoringBatteryOptimizations(getPackageName())) {
            batteryCard.setVisibility(View.VISIBLE);
        } else {
            batteryCard.setVisibility(View.GONE);
        }
    }

    private void requestIgnoreBatteryOptimizations() {
        try {
            Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Exception ignored) {
            }
        }
    }

    private int fetchBytesFromHost(String host) throws Exception {
        HttpURLConnection conn = null;
        try {
            URL url = new URL("http://" + host + ":" + NotesServerService.PORT + "/notes.json?selftest=1");
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(2000);
            conn.setReadTimeout(2000);
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new Exception("HTTP " + code + " on " + host);
            }
            int total = 0;
            try (InputStream is = conn.getInputStream()) {
                byte[] buf = new byte[1024];
                int n;
                while ((n = is.read(buf)) != -1) {
                    total += n;
                }
            }
            return total;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private void runServerSelfTest() {
        NotesServerService.ensureStarted(this);
        final String[] ips = resolveDeviceIps();
        final String activeIp = ips[0] != null ? ips[0] : ips[1];
        new Thread(new Runnable() {
            @Override
            public void run() {
                String msg;
                try {
                    int total = fetchBytesFromHost("127.0.0.1");
                    if (activeIp != null) {
                        fetchBytesFromHost(activeIp);
                        msg = "Server OK · " + activeIp + " (" + total + " B)";
                    } else {
                        msg = "Local server OK (" + total + " B)";
                    }
                } catch (Exception e) {
                    msg = "Server test failed: " + e.getMessage();
                }
                final String finalMsg = msg;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(MainActivity.this, finalMsg, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }).start();
    }

    private LinearLayout makeCard(int bgColor, int strokeColor) {
        LinearLayout layout = new LinearLayout(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(dp(12));
        bg.setStroke(dp(1), strokeColor);
        layout.setBackground(bg);
        layout.setPadding(dp(14), dp(12), dp(14), dp(12));
        return layout;
    }

    private EditText makeInput(String hint, boolean multiline) {
        EditText edit = new EditText(this);
        edit.setHint(hint);
        edit.setHintTextColor(0xFF6E7681);
        edit.setTextColor(0xFFE6EDF3);
        edit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF0D1117);
        bg.setCornerRadius(dp(8));
        bg.setStroke(dp(1), 0xFF30363D);
        edit.setBackground(bg);
        edit.setPadding(dp(12), dp(10), dp(12), dp(10));

        if (multiline) {
            edit.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            edit.setSingleLine(false);
            edit.setMinLines(4);
            edit.setMaxLines(7);
            edit.setGravity(Gravity.TOP | Gravity.START);
        } else {
            edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            edit.setSingleLine(true);
        }
        return edit;
    }

    private Button makePillButton(String text, int bgColor, int textColor) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setAllCaps(false);
        btn.setTextColor(textColor);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        btn.setTypeface(null, Typeface.BOLD);
        btn.setMinHeight(0);
        btn.setMinimumHeight(0);
        btn.setMinWidth(0);
        btn.setMinimumWidth(0);
        btn.setPadding(dp(14), dp(9), dp(14), dp(9));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(dp(8));
        btn.setBackground(bg);
        return btn;
    }

    private LinearLayout.LayoutParams marginBottom(int px) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = px;
        return lp;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
