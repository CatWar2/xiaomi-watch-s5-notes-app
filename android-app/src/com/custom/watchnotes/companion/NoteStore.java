package com.custom.watchnotes.companion;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

/**
 * Thread-safe JSON store for notes.json inside app internal storage.
 */
public final class NoteStore {
    private static final String FILE_NAME = "notes.json";
    private static final Object LOCK = new Object();

    public static final class Note {
        public final int id;
        public final String title;
        public final String body;
        public final String tag;
        public final String createdAt;

        public Note(int id, String title, String body, String tag, String createdAt) {
            this.id = id;
            this.title = title;
            this.body = body;
            this.tag = tag == null ? "" : tag.trim();
            this.createdAt = createdAt;
        }

        public JSONObject toJson() throws JSONException {
            JSONObject obj = new JSONObject();
            obj.put("id", id);
            obj.put("title", title);
            obj.put("body", body);
            if (!tag.isEmpty()) {
                obj.put("tag", tag);
            }
            obj.put("created_at", createdAt);
            return obj;
        }
    }

    private NoteStore() {}

    public static List<Note> getNotes(Context context) {
        synchronized (LOCK) {
            ensureInitialized(context);
            return readNotesLocked(context);
        }
    }

    public static byte[] getRawJsonBytes(Context context) {
        synchronized (LOCK) {
            ensureInitialized(context);
            File file = new File(context.getFilesDir(), FILE_NAME);
            try {
                return readFileBytes(file);
            } catch (IOException e) {
                return "[]\n".getBytes(StandardCharsets.UTF_8);
            }
        }
    }

    public static Note addNote(Context context, String rawTitle, String rawBody, String rawTag) {
        synchronized (LOCK) {
            ensureInitialized(context);
            List<Note> notes = readNotesLocked(context);
            int maxId = 0;
            for (Note n : notes) {
                if (n.id > maxId) {
                    maxId = n.id;
                }
            }
            String body = rawBody == null ? "" : rawBody.trim();
            String title = normalizeTitle(rawTitle, body);
            String tag = normalizeTag(rawTag);
            Note created = new Note(maxId + 1, title, body, tag, nowIsoUtc());
            notes.add(0, created);
            writeNotesLocked(context, notes);
            return created;
        }
    }

    public static void restoreNote(Context context, Note note, int index) {
        if (note == null) return;
        synchronized (LOCK) {
            ensureInitialized(context);
            List<Note> notes = readNotesLocked(context);
            int safeIndex = Math.max(0, Math.min(index, notes.size()));
            notes.add(safeIndex, note);
            writeNotesLocked(context, notes);
        }
    }

    public static boolean updateNote(Context context, int id, String rawTitle, String rawBody, String rawTag) {
        synchronized (LOCK) {
            ensureInitialized(context);
            List<Note> notes = readNotesLocked(context);
            String body = rawBody == null ? "" : rawBody.trim();
            String title = normalizeTitle(rawTitle, body);
            String tag = normalizeTag(rawTag);
            for (int i = 0; i < notes.size(); i++) {
                Note existing = notes.get(i);
                if (existing.id == id) {
                    notes.set(i, new Note(id, title, body, tag, existing.createdAt));
                    writeNotesLocked(context, notes);
                    return true;
                }
            }
            return false;
        }
    }

    public static final int SORT_TITLE_ASC = 1;
    public static final int SORT_TITLE_DESC = 2;
    public static final int SORT_NEWEST = 3;
    public static final int SORT_OLDEST = 4;
    public static final int SORT_TAG_ASC = 5;

    public static boolean moveNote(Context context, int id, int delta) {
        if (delta == 0) return false;
        synchronized (LOCK) {
            ensureInitialized(context);
            List<Note> notes = readNotesLocked(context);
            for (int i = 0; i < notes.size(); i++) {
                if (notes.get(i).id == id) {
                    int target = i + delta;
                    if (target < 0 || target >= notes.size()) {
                        return false;
                    }
                    Collections.swap(notes, i, target);
                    writeNotesLocked(context, notes);
                    return true;
                }
            }
            return false;
        }
    }

    public static boolean moveNoteToTop(Context context, int id) {
        synchronized (LOCK) {
            ensureInitialized(context);
            List<Note> notes = readNotesLocked(context);
            for (int i = 1; i < notes.size(); i++) {
                if (notes.get(i).id == id) {
                    Note n = notes.remove(i);
                    notes.add(0, n);
                    writeNotesLocked(context, notes);
                    return true;
                }
            }
            return false;
        }
    }

    public static void sortNotes(Context context, final int mode) {
        synchronized (LOCK) {
            ensureInitialized(context);
            List<Note> notes = readNotesLocked(context);
            Collections.sort(notes, new Comparator<Note>() {
                @Override
                public int compare(Note a, Note b) {
                    switch (mode) {
                        case SORT_TITLE_ASC:
                            return String.CASE_INSENSITIVE_ORDER.compare(a.title, b.title);
                        case SORT_TITLE_DESC:
                            return String.CASE_INSENSITIVE_ORDER.compare(b.title, a.title);
                        case SORT_NEWEST: {
                            int cmp = b.createdAt.compareTo(a.createdAt);
                            return cmp != 0 ? cmp : Integer.compare(b.id, a.id);
                        }
                        case SORT_OLDEST: {
                            int cmp = a.createdAt.compareTo(b.createdAt);
                            return cmp != 0 ? cmp : Integer.compare(a.id, b.id);
                        }
                        case SORT_TAG_ASC: {
                            boolean aEmpty = a.tag.isEmpty();
                            boolean bEmpty = b.tag.isEmpty();
                            if (aEmpty != bEmpty) return aEmpty ? 1 : -1;
                            int tCmp = String.CASE_INSENSITIVE_ORDER.compare(a.tag, b.tag);
                            return tCmp != 0 ? tCmp : String.CASE_INSENSITIVE_ORDER.compare(a.title, b.title);
                        }
                        default:
                            return 0;
                    }
                }
            });
            writeNotesLocked(context, notes);
        }
    }

    public static List<String> getAllTags(List<Note> notes) {
        Set<String> set = new LinkedHashSet<>();
        if (notes != null) {
            for (Note n : notes) {
                if (n.tag != null && !n.tag.isEmpty()) {
                    set.add(n.tag);
                }
            }
        }
        List<String> list = new ArrayList<>(set);
        Collections.sort(list, String.CASE_INSENSITIVE_ORDER);
        return list;
    }

    private static String normalizeTag(String rawTag) {
        if (rawTag == null) return "";
        String cleaned = rawTag.replaceFirst("^#+", "").replace("\n", " ").trim();
        if (cleaned.length() > 24) {
            cleaned = cleaned.substring(0, 24).trim();
        }
        return cleaned;
    }

    public static int deleteNote(Context context, int id) {
        synchronized (LOCK) {
            ensureInitialized(context);
            List<Note> notes = readNotesLocked(context);
            for (int i = 0; i < notes.size(); i++) {
                if (notes.get(i).id == id) {
                    notes.remove(i);
                    writeNotesLocked(context, notes);
                    return i;
                }
            }
            return -1;
        }
    }

    public static void clearNotes(Context context) {
        synchronized (LOCK) {
            writeNotesLocked(context, new ArrayList<Note>());
        }
    }

    private static String normalizeTitle(String rawTitle, String body) {
        String trimmed = rawTitle == null ? "" : rawTitle.trim();
        if (!trimmed.isEmpty()) {
            return trimmed;
        }
        if (body != null && !body.isEmpty()) {
            String[] lines = body.replace("\r\n", "\n").split("\n");
            for (String line : lines) {
                String candidate = line.trim().replaceFirst("^#{1,4}\\s+", "").trim();
                if (!candidate.isEmpty()) {
                    if (candidate.length() > 32) {
                        return candidate.substring(0, 29).trim() + "...";
                    }
                    return candidate;
                }
            }
        }
        return "Untitled";
    }

    private static void ensureInitialized(Context context) {
        File file = new File(context.getFilesDir(), FILE_NAME);
        if (file.exists()) {
            return;
        }
        List<Note> defaults = new ArrayList<>();
        String ts = nowIsoUtc();
        defaults.add(new Note(
                1,
                "Welcome to Watch Notes",
                "Paste any text in the phone app, tap Add Note, then tap Sync Notes on your Watch S5.\n\nNotes stay cached on the watch for offline reading.",
                "Info",
                ts));
        defaults.add(new Note(
                2,
                "Quick Tips",
                "You can also Share text from any Android app directly to Watch Notes.\n\nTap any note on your phone to edit it, or tap Delete to remove it.",
                "Info",
                ts));
        writeNotesLocked(context, defaults);
    }

    private static List<Note> readNotesLocked(Context context) {
        File file = new File(context.getFilesDir(), FILE_NAME);
        List<Note> result = new ArrayList<>();
        try {
            String raw = new String(readFileBytes(file), StandardCharsets.UTF_8).trim();
            if (raw.isEmpty()) {
                return result;
            }
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) continue;
                result.add(new Note(
                        obj.optInt("id", i + 1),
                        obj.optString("title", "Untitled"),
                        obj.optString("body", ""),
                        obj.optString("tag", ""),
                        obj.optString("created_at", "")));
            }
        } catch (IOException | JSONException ignored) {
            // Return empty list if file is corrupted or unreadable.
        }
        return result;
    }

    private static void writeNotesLocked(Context context, List<Note> notes) {
        JSONArray arr = new JSONArray();
        for (Note n : notes) {
            try {
                arr.put(n.toJson());
            } catch (JSONException ignored) {
            }
        }
        File target = new File(context.getFilesDir(), FILE_NAME);
        File tmp = new File(context.getFilesDir(), FILE_NAME + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            String json = arr.toString(2) + "\n";
            fos.write(json.getBytes(StandardCharsets.UTF_8));
            fos.getFD().sync();
        } catch (IOException | JSONException e) {
            return;
        }
        if (!tmp.renameTo(target)) {
            target.delete();
            tmp.renameTo(target);
        }
    }

    private static byte[] readFileBytes(File file) throws IOException {
        try (FileInputStream fis = new FileInputStream(file);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) != -1) {
                bos.write(buf, 0, n);
            }
            return bos.toByteArray();
        }
    }

    private static String nowIsoUtc() {
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
        return fmt.format(new Date());
    }
}
