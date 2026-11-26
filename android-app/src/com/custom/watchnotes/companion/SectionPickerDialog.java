package com.custom.watchnotes.companion;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Interactive section-title picker for documents in Watch Notes.
 * Stores chosen sections as standard "# Title" heading lines in the note body
 * so Watch S5 renders only user-selected sections without auto-guessing.
 */
public final class SectionPickerDialog {

    public interface OnApplyListener {
        void onApply(String updatedBody);
    }

    private static final Pattern HEADING_PATTERN = Pattern.compile("^\\s*#{1,4}\\s+(.+)$");
    private static final int MAX_DIRECT_LINE_LEN = 75;

    private SectionPickerDialog() {}

    public static String extractHeadingTitle(String line) {
        if (line == null) return null;
        Matcher m = HEADING_PATTERN.matcher(line);
        if (m.matches()) {
            String title = m.group(1).trim();
            return title.isEmpty() ? null : title;
        }
        return null;
    }

    public static int countSections(String body) {
        if (body == null || body.isEmpty()) return 0;
        String normalized = body.replace("\r\n", "\n").replace("\r", "\n");
        int count = 0;
        for (String line : normalized.split("\n", -1)) {
            if (extractHeadingTitle(line) != null) {
                count++;
            }
        }
        return count;
    }

    public static void show(final Context ctx, String noteTitle, String initialBody,
                            final OnApplyListener listener) {
        final String safeBody = initialBody == null ? "" : initialBody;
        if (safeBody.trim().isEmpty()) {
            Toast.makeText(ctx, "Adaugă sau lipește mai întâi textul documentului", Toast.LENGTH_SHORT).show();
            return;
        }

        final String normalized = safeBody.replace("\r\n", "\n").replace("\r", "\n");
        final List<String> lines = new ArrayList<>(Arrays.asList(normalized.split("\n", -1)));
        final List<Boolean> addedByPicker = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            addedByPicker.add(Boolean.FALSE);
        }

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0D1117);
        root.setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 14), dp(ctx, 8));

        // Summary + quick utility bar
        LinearLayout topBar = new LinearLayout(ctx);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(ctx, 2), 0, dp(ctx, 2), dp(ctx, 8));
        root.addView(topBar);

        final TextView countView = new TextView(ctx);
        countView.setTextColor(0xFF4FC3F7);
        countView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        countView.setTypeface(null, Typeface.BOLD);
        topBar.addView(countView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final Button splitBtn = makeMiniBtn(ctx, "Împarte text", 0xFF21262D, 0xFFE6EDF3);
        LinearLayout.LayoutParams splitLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        splitLp.setMarginEnd(dp(ctx, 6));
        topBar.addView(splitBtn, splitLp);

        final Button clearAllBtn = makeMiniBtn(ctx, "Golește #", 0xFF2D1619, 0xFFFF7B72);
        topBar.addView(clearAllBtn);

        TextView helpText = new TextView(ctx);
        helpText.setText("Alege liniile care sunt deja titluri («Linia = Titlu») sau adaugă un titlu nou deasupra unui paragraf («+ Titlu»).");
        helpText.setTextColor(0xFF8B949E);
        helpText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        helpText.setPadding(dp(ctx, 2), 0, dp(ctx, 2), dp(ctx, 8));
        root.addView(helpText);

        final ScrollView scrollView = new ScrollView(ctx);
        int maxListHeight = Math.round(ctx.getResources().getDisplayMetrics().heightPixels * 0.56f);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, maxListHeight);
        root.addView(scrollView, scrollLp);

        final LinearLayout listContainer = new LinearLayout(ctx);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        scrollView.addView(listContainer, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final Runnable[] refreshRef = new Runnable[1];
        refreshRef[0] = new Runnable() {
            @Override
            public void run() {
                final int savedScrollY = scrollView.getScrollY();
                listContainer.removeAllViews();

                int sectionCount = 0;
                int nonEmptyCount = 0;
                int totalChars = 0;
                for (String l : lines) {
                    String t = l.trim();
                    if (!t.isEmpty()) {
                        nonEmptyCount++;
                        totalChars += t.length();
                        if (extractHeadingTitle(t) != null) {
                            sectionCount++;
                        }
                    }
                }

                countView.setText(sectionCount == 1
                        ? "1 secțiune aleasă"
                        : sectionCount + " secțiuni alese");
                clearAllBtn.setVisibility(sectionCount > 0 ? View.VISIBLE : View.GONE);
                splitBtn.setVisibility(nonEmptyCount <= 2 && totalChars > 350 ? View.VISIBLE : View.GONE);

                int secNumber = 0;
                for (int i = 0; i < lines.size(); i++) {
                    final int idx = i;
                    final String rawLine = lines.get(i);
                    final String trimmed = rawLine.trim();
                    if (trimmed.isEmpty()) {
                        continue;
                    }

                    final String headingTitle = extractHeadingTitle(trimmed);
                    LinearLayout rowCard = new LinearLayout(ctx);
                    rowCard.setOrientation(LinearLayout.VERTICAL);
                    int pad = dp(ctx, 10);
                    rowCard.setPadding(pad, dp(ctx, 8), pad, dp(ctx, 8));

                    GradientDrawable bg = new GradientDrawable();
                    bg.setCornerRadius(dp(ctx, 8));
                    if (headingTitle != null) {
                        secNumber++;
                        bg.setColor(0xFF13263A);
                        bg.setStroke(dp(ctx, 1), 0xFF388BFD);
                    } else {
                        bg.setColor(0xFF161B22);
                        bg.setStroke(dp(ctx, 1), 0xFF30363D);
                    }
                    rowCard.setBackground(bg);

                    if (headingTitle != null) {
                        TextView badgeView = new TextView(ctx);
                        badgeView.setText("SECȚIUNE " + secNumber);
                        badgeView.setTextColor(0xFF58A6FF);
                        badgeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
                        badgeView.setTypeface(null, Typeface.BOLD);
                        rowCard.addView(badgeView);

                        TextView titleView = new TextView(ctx);
                        titleView.setText("# " + headingTitle);
                        titleView.setTextColor(0xFFFFFFFF);
                        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                        titleView.setTypeface(null, Typeface.BOLD);
                        titleView.setPadding(0, dp(ctx, 2), 0, dp(ctx, 6));
                        rowCard.addView(titleView);

                        LinearLayout actions = new LinearLayout(ctx);
                        actions.setOrientation(LinearLayout.HORIZONTAL);
                        rowCard.addView(actions);

                        Button editSecBtn = makeMiniBtn(ctx, "Editează", 0xFF1E3A5F, 0xFFFFFFFF);
                        editSecBtn.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                promptEditHeading(ctx, headingTitle, new HeadingEditCallback() {
                                    @Override
                                    public void onRename(String newTitle) {
                                        lines.set(idx, "# " + newTitle);
                                        refreshRef[0].run();
                                    }

                                    @Override
                                    public void onConvertToPlainText() {
                                        lines.set(idx, headingTitle);
                                        addedByPicker.set(idx, Boolean.FALSE);
                                        refreshRef[0].run();
                                    }

                                    @Override
                                    public void onDeleteLine() {
                                        lines.remove(idx);
                                        addedByPicker.remove(idx);
                                        refreshRef[0].run();
                                    }
                                });
                            }
                        });
                        LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        eLp.setMarginEnd(dp(ctx, 6));
                        actions.addView(editSecBtn, eLp);

                        String removeLabel = Boolean.TRUE.equals(addedByPicker.get(idx))
                                ? "Șterge titlul"
                                : "Scoate #";
                        Button removeBtn = makeMiniBtn(ctx, removeLabel, 0xFF2D1619, 0xFFFF7B72);
                        removeBtn.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                if (Boolean.TRUE.equals(addedByPicker.get(idx))) {
                                    lines.remove(idx);
                                    addedByPicker.remove(idx);
                                } else {
                                    lines.set(idx, headingTitle);
                                }
                                refreshRef[0].run();
                            }
                        });
                        actions.addView(removeBtn);
                    } else {
                        TextView bodyPreview = new TextView(ctx);
                        bodyPreview.setText(trimmed);
                        bodyPreview.setTextColor(0xFFD0D7DE);
                        bodyPreview.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                        bodyPreview.setMaxLines(3);
                        bodyPreview.setEllipsize(TextUtils.TruncateAt.END);
                        bodyPreview.setPadding(0, 0, 0, dp(ctx, 6));
                        rowCard.addView(bodyPreview);

                        LinearLayout actions = new LinearLayout(ctx);
                        actions.setOrientation(LinearLayout.HORIZONTAL);
                        rowCard.addView(actions);

                        Button addAboveBtn = makeMiniBtn(ctx, "+ Titlu deasupra", 0xFF1F6FEB, 0xFFFFFFFF);
                        addAboveBtn.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                promptNewHeading(ctx, suggestShortTitle(trimmed), new TitleCallback() {
                                    @Override
                                    public void onTitleEntered(String title) {
                                        lines.add(idx, "# " + title);
                                        addedByPicker.add(idx, Boolean.TRUE);
                                        refreshRef[0].run();
                                    }
                                });
                            }
                        });
                        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        aLp.setMarginEnd(dp(ctx, 6));
                        actions.addView(addAboveBtn, aLp);

                        if (trimmed.length() <= MAX_DIRECT_LINE_LEN) {
                            Button markLineBtn = makeMiniBtn(ctx, "Linia = Titlu", 0xFF21262D, 0xFF4FC3F7);
                            markLineBtn.setOnClickListener(new View.OnClickListener() {
                                @Override
                                public void onClick(View v) {
                                    String clean = trimmed.replaceFirst("^#{1,4}\\s+", "").trim();
                                    lines.set(idx, "# " + clean);
                                    addedByPicker.set(idx, Boolean.FALSE);
                                    refreshRef[0].run();
                                }
                            });
                            actions.addView(markLineBtn);
                        }
                    }

                    LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    cardLp.bottomMargin = dp(ctx, 7);
                    listContainer.addView(rowCard, cardLp);
                }

                scrollView.post(new Runnable() {
                    @Override
                    public void run() {
                        scrollView.scrollTo(0, savedScrollY);
                    }
                });
            }
        };

        clearAllBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                for (int i = lines.size() - 1; i >= 0; i--) {
                    String h = extractHeadingTitle(lines.get(i));
                    if (h != null) {
                        if (Boolean.TRUE.equals(addedByPicker.get(i))) {
                            lines.remove(i);
                            addedByPicker.remove(i);
                        } else {
                            lines.set(i, h);
                        }
                    }
                }
                refreshRef[0].run();
            }
        });

        splitBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                List<String> expanded = new ArrayList<>();
                List<Boolean> expandedFlags = new ArrayList<>();
                for (int i = 0; i < lines.size(); i++) {
                    String l = lines.get(i).trim();
                    if (l.isEmpty()) continue;
                    if (extractHeadingTitle(l) == null && l.length() > 180) {
                        String[] sentences = l.split("(?<=[.!?])\\s+");
                        for (String s : sentences) {
                            String st = s.trim();
                            if (!st.isEmpty()) {
                                expanded.add(st);
                                expandedFlags.add(Boolean.FALSE);
                            }
                        }
                    } else {
                        expanded.add(lines.get(i));
                        expandedFlags.add(addedByPicker.get(i));
                    }
                }
                lines.clear();
                lines.addAll(expanded);
                addedByPicker.clear();
                addedByPicker.addAll(expandedFlags);
                refreshRef[0].run();
            }
        });

        refreshRef[0].run();

        String dialogTitle = (noteTitle != null && !noteTitle.trim().isEmpty())
                ? "Secțiuni: " + noteTitle.trim()
                : "Alege titlurile secțiunilor";

        new AlertDialog.Builder(ctx)
                .setTitle(dialogTitle)
                .setView(root)
                .setPositiveButton("Salvează", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (listener != null) {
                            listener.onApply(joinLines(lines));
                        }
                    }
                })
                .setNegativeButton("Anulează", null)
                .show();
    }

    private interface TitleCallback {
        void onTitleEntered(String title);
    }

    private interface HeadingEditCallback {
        void onRename(String newTitle);
        void onConvertToPlainText();
        void onDeleteLine();
    }

    private static void promptNewHeading(final Context ctx, String suggested,
                                         final TitleCallback cb) {
        final EditText input = new EditText(ctx);
        input.setHint("Titlu secțiune (ex: Introducere)");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        if (suggested != null && !suggested.isEmpty()) {
            input.setText(suggested);
            input.selectAll();
        }

        LinearLayout box = wrapDialogInput(ctx, input);
        new AlertDialog.Builder(ctx)
                .setTitle("Titlu secțiune nouă")
                .setView(box)
                .setPositiveButton("Adaugă", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String val = cleanSectionTitle(input.getText().toString());
                        if (!val.isEmpty()) {
                            cb.onTitleEntered(val);
                        }
                    }
                })
                .setNegativeButton("Anulează", null)
                .show();
    }

    private static void promptEditHeading(final Context ctx, String currentTitle,
                                          final HeadingEditCallback cb) {
        final EditText input = new EditText(ctx);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setText(currentTitle);
        input.setSelection(currentTitle.length());

        LinearLayout box = wrapDialogInput(ctx, input);
        new AlertDialog.Builder(ctx)
                .setTitle("Editează titlul secțiunii")
                .setView(box)
                .setPositiveButton("Salvează", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String val = cleanSectionTitle(input.getText().toString());
                        if (!val.isEmpty()) {
                            cb.onRename(val);
                        }
                    }
                })
                .setNeutralButton("Text normal", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        cb.onConvertToPlainText();
                    }
                })
                .setNegativeButton("Șterge rând", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        cb.onDeleteLine();
                    }
                })
                .show();
    }

    private static LinearLayout wrapDialogInput(Context ctx, EditText input) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(ctx, 20), dp(ctx, 10), dp(ctx, 20), dp(ctx, 4));
        box.addView(input);
        return box;
    }

    private static String cleanSectionTitle(String raw) {
        return raw == null ? "" : raw.replaceFirst("^#{1,4}\\s+", "").replace("\n", " ").trim();
    }

    private static String suggestShortTitle(String trimmedLine) {
        if (trimmedLine == null) return "";
        String[] words = trimmedLine.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        int limit = Math.min(words.length, 4);
        for (int i = 0; i < limit; i++) {
            if (i > 0) sb.append(' ');
            sb.append(words[i]);
        }
        String res = sb.toString().replaceAll("[,:;]+$", "").trim();
        if (res.length() > 32) {
            return res.substring(0, 32).trim();
        }
        return res;
    }

    private static String joinLines(List<String> lines) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(lines.get(i));
        }
        return sb.toString();
    }

    private static Button makeMiniBtn(Context ctx, String label, int bgColor, int textColor) {
        Button b = new Button(ctx);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(textColor);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        b.setTypeface(null, Typeface.BOLD);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(ctx, 10), dp(ctx, 5), dp(ctx, 10), dp(ctx, 5));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(dp(ctx, 7));
        b.setBackground(bg);
        return b;
    }

    private static int dp(Context ctx, int v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
