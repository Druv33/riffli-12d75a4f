package app.riffli;

import android.app.Activity;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.view.*;
import android.widget.*;

import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;

/** Read-only album workspace. A system picker scopes the grant to a folder or specific files. */
public final class AlbumActivity extends Activity {
    private static final int FOLDER = 100, FILES = 101;
    private static final int INK = 0xff252227, RED = 0xffc92c2d, PAPER = 0xfffffbf5;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final ExecutorService thumbs = Executors.newFixedThreadPool(2);
    private final List<AlbumIndex.Photo> photos = new ArrayList<>(), shown = new ArrayList<>();
    private final Set<String> selected = new LinkedHashSet<>();
    private TextView status, note;
    private LinearLayout actions, sources;
    private ListView list;
    private Adapter adapter;
    private Button share, compareButton;
    private boolean reviewing;
    private ProgressBar progress;
    private volatile boolean cancelled;
    private String intentMode;
    private String owner;
    private int skipped, unverified;

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView label(String s, int size, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(INK);
        t.setTextSize(size);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(4), 0, dp(4));
        return t;
    }

    private Button button(String title, boolean primary, Runnable action) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(title);
        b.setTextSize(13);
        b.setTextColor(primary ? Color.WHITE : INK);
        b.setPadding(dp(13), dp(6), dp(13), dp(6));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(24));
        g.setColor(primary ? RED : 0xfff2ede5);
        b.setBackground(g);
        b.setMinHeight(dp(44));
        b.setMinimumHeight(dp(44));
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private LinearLayout row(LinearLayout parent) {
        HorizontalScrollView h = new HorizontalScrollView(this);
        h.setHorizontalScrollBarEnabled(false);
        h.setPadding(0, dp(6), 0, dp(6));
        LinearLayout l = new LinearLayout(this);
        h.addView(l);
        parent.addView(h, new LinearLayout.LayoutParams(-1, -2));
        return l;
    }

    private void add(LinearLayout l, Button b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.setMarginEnd(dp(8));
        l.addView(b, p);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        owner = getSharedPreferences("riff", 0).getString("userId", "");
        String explicit = getIntent().getStringExtra("account");
        if (explicit != null) owner = explicit;
        intentMode = getIntent().getStringExtra("mode");
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow()
                .getDecorView()
                .setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                                | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(PAPER);
        root.setPadding(dp(18), dp(36), dp(18), dp(24));
        root.setOnApplyWindowInsetsListener(
                (v, in) -> {
                    v.setPadding(
                            dp(18),
                            dp(12) + in.getSystemWindowInsetTop(),
                            dp(18),
                            dp(14) + in.getSystemWindowInsetBottom());
                    return in;
                });
        root.addView(label("RIFFLI    /    ON THIS PHONE", 11, true));
        root.addView(label("Album review", 26, true));
        status =
                label(
                        "Pick a folder to scan every readable image inside it and its subfolders."
                            + " You can also choose individual photos.",
                        15,
                        false);
        root.addView(status);
        sources = row(root);
        add(sources, button("Choose album folder", true, () -> pick(true)));
        add(sources, button("Choose photos", false, () -> pick(false)));
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setVisibility(View.GONE);
        root.addView(progress, new LinearLayout.LayoutParams(-1, dp(6)));
        note =
                label(
                        "The folder scan stays on your phone. Optional AI comparison sends only the"
                            + " previews you confirm.",
                        13,
                        false);
        root.addView(note);
        actions = row(root);
        actions.setVisibility(View.GONE);
        add(actions, button("Best", false, () -> choose("best", 1)));
        add(actions, button("Top 4", false, () -> choose("best", 4)));
        add(actions, button("Exact copies", false, () -> choose("duplicates", 0)));
        add(actions, button("Similar", false, () -> choose("similar", 0)));
        add(actions, button("Clear", false, () -> choose("all", 0)));
        list = new ListView(this);
        list.setDividerHeight(dp(1));
        adapter = new Adapter();
        list.setAdapter(adapter);
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        compareButton = button("AI compare", false, this::review);
        compareButton.setVisibility(View.GONE);
        root.addView(compareButton, new LinearLayout.LayoutParams(-1, dp(42)));
        LinearLayout bottom = new LinearLayout(this);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        add(bottom, button("Close", false, this::finish));
        share = button("Share selection", true, this::share);
        share.setVisibility(View.GONE);
        bottom.addView(share, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(bottom);
        setContentView(root);
        if (state == null && intentMode != null)
            root.post(
                    () -> {
                        if (!cancelled && !isFinishing()) pick(true);
                    });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (owner.isEmpty()
                || (!getIntent().hasExtra("account")
                        && !owner.equals(
                                getSharedPreferences("riff", 0).getString("userId", "")))) {
            finish();
            return;
        }
        RiffBubbleService.hideNow(this);
    }

    @Override
    protected void onDestroy() {
        cancelled = true;
        io.shutdownNow();
        thumbs.shutdownNow();
        super.onDestroy();
        if (RiffAccessibilityService.instance != null)
            RiffAccessibilityService.instance.refreshWindow();
    }

    private void pick(boolean tree) {
        Intent i =
                new Intent(tree ? Intent.ACTION_OPEN_DOCUMENT_TREE : Intent.ACTION_OPEN_DOCUMENT);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (!tree)
            i.addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("image/*")
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try {
            startActivityForResult(i, tree ? FOLDER : FILES);
        } catch (ActivityNotFoundException e) {
            status.setText("No folder picker found. Try Choose photos.");
        }
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (result != RESULT_OK || data == null || (code != FOLDER && code != FILES)) return;
        List<Uri> uris = new ArrayList<>();
        ClipData clip = data.getClipData();
        if (code == FILES && clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++)
                if (clip.getItemAt(i).getUri() != null) uris.add(clip.getItemAt(i).getUri());
        } else if (data.getData() != null) uris.add(data.getData());
        if (uris.isEmpty()) return;
        compareButton.setVisibility(View.GONE);
        skipped = unverified = 0;
        shown.clear();
        photos.clear();
        selected.clear();
        adapter.notifyDataSetChanged();
        status.setText("Reading your selection…");
        note.setText("Keep this view open. Close to cancel the scan.");
        actions.setVisibility(View.GONE);
        sources.setVisibility(View.GONE);
        share.setVisibility(View.GONE);
        progress.setVisibility(View.VISIBLE);
        progress.setIndeterminate(true);
        io.execute(() -> scan(code == FOLDER, uris));
    }

    private static final class Entry {
        final Uri uri;
        final String name;
        final long size;

        Entry(Uri uri, String name, long size) {
            this.uri = uri;
            this.name = name;
            this.size = size;
        }
    }

    private void entries(Uri root, List<Entry> files) {
        ArrayDeque<String> ids = new ArrayDeque<>();
        Set<String> seen = new HashSet<>();
        ids.add(DocumentsContract.getTreeDocumentId(root));
        while (!ids.isEmpty() && !cancelled) {
            String folder = ids.removeFirst();
            if (!seen.add(folder)) continue;
            Uri uri = DocumentsContract.buildChildDocumentsUriUsingTree(root, folder);
            try (Cursor c =
                    getContentResolver()
                            .query(
                                    uri,
                                    new String[] {
                                        Document.COLUMN_DOCUMENT_ID,
                                        Document.COLUMN_DISPLAY_NAME,
                                        Document.COLUMN_MIME_TYPE,
                                        Document.COLUMN_SIZE
                                    },
                                    null,
                                    null,
                                    null)) {
                if (c == null) {
                    skipped++;
                    continue;
                }
                while (!cancelled && c.moveToNext()) {
                    String id = c.getString(0), type = c.getString(2);
                    if (id == null) continue;
                    if (Document.MIME_TYPE_DIR.equals(type)) ids.addLast(id);
                    else if (type != null && type.startsWith("image/"))
                        files.add(
                                new Entry(
                                        DocumentsContract.buildDocumentUriUsingTree(root, id),
                                        c.getString(1),
                                        c.isNull(3) ? -1 : c.getLong(3)));
                }
            } catch (RuntimeException invalid) {
                skipped++;
            }
        }
    }

    private Entry entry(Uri u) {
        try (Cursor c =
                getContentResolver()
                        .query(
                                u,
                                new String[] {Document.COLUMN_DISPLAY_NAME, Document.COLUMN_SIZE},
                                null,
                                null,
                                null)) {
            if (c != null && c.moveToFirst())
                return new Entry(u, c.getString(0), c.isNull(1) ? -1 : c.getLong(1));
        } catch (RuntimeException ignored) {
        }
        return new Entry(u, u.getLastPathSegment(), -1);
    }

    private void scan(boolean tree, List<Uri> uris) {
        List<Entry> files = new ArrayList<>();
        List<AlbumIndex.Photo> ranked = new ArrayList<>();
        try {
            if (tree) entries(uris.get(0), files);
            else
                for (Uri u : new LinkedHashSet<>(uris))
                    if ("content".equals(u.getScheme())) files.add(entry(u));
            Map<Long, Integer> sizes = new HashMap<>();
            for (Entry e : files) sizes.put(e.size, 1 + sizes.getOrDefault(e.size, 0));
            int total = files.size(), count = 0;
            boolean unknown = sizes.containsKey(-1L);
            Set<String> seen = new HashSet<>();
            for (Entry e : files) {
                if (cancelled) return;
                if (count % 8 == 0) {
                    final int n = count;
                    runOnUiThread(
                            () -> {
                                if (!cancelled) {
                                    status.setText("Checking " + n + " of " + total + " photos…");
                                    progress.setIndeterminate(false);
                                    progress.setMax(total);
                                    progress.setProgress(n);
                                }
                            });
                }
                count++;
                if (!seen.add(e.uri.toString())) continue;
                try {
                    int[] dims = new int[2];
                    Bitmap sample = sample(e.uri, 128, dims);
                    if (sample == null) {
                        skipped++;
                        continue;
                    }
                    Bitmap tiny = Bitmap.createScaledBitmap(sample, 64, 64, true);
                    int[] px = new int[4096];
                    tiny.getPixels(px, 0, 64, 0, 0, 64, 64);
                    if (tiny != sample) tiny.recycle();
                    sample.recycle();
                    AlbumIndex.Photo p =
                            new AlbumIndex.Photo(
                                    e.uri.toString(),
                                    e.name == null ? "Photo " + count : e.name,
                                    dims[0],
                                    dims[1],
                                    e.size,
                                    px);
                    if (unknown || sizes.get(e.size) > 1) {
                        try {
                            p.sha = digest(e.uri);
                        } catch (Exception badHash) {
                            unverified++;
                        }
                    }
                    ranked.add(p);
                } catch (Exception badPhoto) {
                    skipped++;
                }
            }
            if (cancelled) return;
            AlbumIndex.rank(ranked);
        } catch (RuntimeException badFolder) {
            skipped++;
        }
        runOnUiThread(
                () -> {
                    if (cancelled) return;
                    photos.addAll(ranked);
                    progress.setVisibility(View.GONE);
                    sources.setVisibility(View.VISIBLE);
                    if (photos.isEmpty()) {
                        status.setText(
                                "No readable photos found. Choose another folder or select photos"
                                    + " directly.");
                        note.setText("Some cloud albums are available only through Choose photos.");
                        return;
                    }
                    actions.setVisibility(View.VISIBLE);
                    share.setVisibility(View.VISIBLE);
                    choose(
                            "duplicates".equals(intentMode) ? "duplicates" : "best",
                            "top5".equals(intentMode) ? 5 : "top4".equals(intentMode) ? 4 : 1);
                });
    }

    private Bitmap sample(Uri u, int target, int[] dims) throws IOException {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        try (InputStream stream = getContentResolver().openInputStream(u)) {
            if (stream == null) return null;
            BitmapFactory.decodeStream(stream, null, opts);
        }
        int w = opts.outWidth, h = opts.outHeight;
        if (w <= 0 || h <= 0 || w > 200000 || h > 200000) return null;
        dims[0] = w;
        dims[1] = h;
        opts.inJustDecodeBounds = false;
        opts.inSampleSize = 1;
        while (Math.max(w, h) / opts.inSampleSize > target * 2) opts.inSampleSize *= 2;
        Bitmap decoded;
        try (InputStream stream = getContentResolver().openInputStream(u)) {
            decoded = stream == null ? null : BitmapFactory.decodeStream(stream, null, opts);
        }
        if (decoded == null || target < 160) return decoded;
        try (InputStream stream = getContentResolver().openInputStream(u)) {
            if (stream == null) return decoded;
            int orientation =
                    new android.media.ExifInterface(stream)
                            .getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1);
            Matrix m = new Matrix();
            switch (orientation) {
                case 2:
                    m.setScale(-1, 1);
                    break;
                case 3:
                    m.setRotate(180);
                    break;
                case 4:
                    m.setScale(1, -1);
                    break;
                case 5:
                    m.setRotate(90);
                    m.postScale(-1, 1);
                    break;
                case 6:
                    m.setRotate(90);
                    break;
                case 7:
                    m.setRotate(-90);
                    m.postScale(-1, 1);
                    break;
                case 8:
                    m.setRotate(-90);
                    break;
                default:
                    return decoded;
            }
            Bitmap rotated =
                    Bitmap.createBitmap(
                            decoded, 0, 0, decoded.getWidth(), decoded.getHeight(), m, true);
            if (rotated != decoded) decoded.recycle();
            return rotated;
        } catch (Exception ignored) {
            return decoded;
        }
    }

    private String digest(Uri uri) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] part = new byte[65536];
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException();
            int read;
            while ((read = in.read(part)) != -1) {
                if (cancelled) throw new InterruptedIOException();
                digest.update(part, 0, read);
            }
        }
        return android.util.Base64.encodeToString(digest.digest(), android.util.Base64.NO_WRAP);
    }

    private void choose(String mode, int n) {
        shown.clear();
        selected.clear();
        int copies = 0, similar = 0;
        for (AlbumIndex.Photo p : photos) {
            if (p.exact()) copies++;
            else if (p.keeper != null) similar++;
            if (mode.equals("duplicates")
                    ? p.exact()
                    : mode.equals("similar") ? p.keeper != null && !p.exact() : true) shown.add(p);
        }
        if (mode.equals("best") || mode.equals("duplicates"))
            selected.addAll(AlbumIndex.select(photos, mode.equals("duplicates"), n));
        status.setText(
                photos.size()
                        + " checked   ·   "
                        + copies
                        + " exact copies   ·   "
                        + similar
                        + " similar"
                        + (skipped > 0 ? "   ·   " + skipped + " skipped" : "")
                        + (unverified > 0 ? "   ·   " + unverified + " unverified" : ""));
        note.setText(
                shown.isEmpty()
                        ? "No matches here. Tap Best to see the full list."
                        : "Ranked by detail, exposure and resolution. Tap to open. Select 2–4 for"
                              + " optional AI comparison.");
        adapter.notifyDataSetChanged();
        list.setSelection(0);
        updateSelection();
    }

    private void updateSelection() {
        boolean show = !reviewing && selected.size() >= 2 && selected.size() <= 4;
        compareButton.setVisibility(show ? View.VISIBLE : View.GONE);
        compareButton.setText("Compare " + selected.size() + " with AI · 1 credit");
        share.setText("Share selected (" + selected.size() + ")");
        share.setEnabled(!selected.isEmpty() && !reviewing);
        share.setAlpha(selected.isEmpty() ? .48f : 1f);
    }

    private void open(String id) {
        try {
            startActivity(
                    new Intent(Intent.ACTION_VIEW)
                            .setDataAndType(Uri.parse(id), "image/*")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, "No viewer available.", Toast.LENGTH_SHORT).show();
        }
    }

    private void review() {
        if (reviewing) return;
        if (selected.size() < 2 || selected.size() > 4) {
            Toast.makeText(this, "Select two to four photos to compare.", Toast.LENGTH_LONG).show();
            return;
        }
        RiffApi api = new RiffApi(this);
        if (!api.valid()
                || !owner.equals(getSharedPreferences("riff", 0).getString("userId", ""))) {
            Toast.makeText(
                            this,
                            "Open Riffli and start the bubble to use cloud comparison.",
                            Toast.LENGTH_LONG)
                    .show();
            return;
        }
        ArrayList<AlbumIndex.Photo> chosen = new ArrayList<>();
        StringBuilder names = new StringBuilder();
        for (AlbumIndex.Photo p : photos)
            if (selected.contains(p.id)) {
                chosen.add(p);
                names.append(chosen.size())
                        .append(". ")
                        .append(RiffIntent.cut(p.name, 48))
                        .append('\n');
            }
        EditText goal = new EditText(this);
        goal.setHint("e.g. casual LinkedIn portrait");
        goal.setMaxLines(3);
        goal.setFilters(
                new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(400)});
        new android.app.AlertDialog.Builder(this)
                .setTitle("Compare " + chosen.size() + " photos?")
                .setMessage(
                        "Send only these previews and your goal to cloud AI. A successful"
                            + " comparison costs 1 credit.\n\n"
                                + names
                                + "\nWhat will you use the photo for?")
                .setView(goal)
                .setNegativeButton("Cancel", null)
                .setPositiveButton(
                        "Compare · 1 credit",
                        (d, n) -> {
                            String purpose = goal.getText().toString().trim();
                            reviewing = true;
                            updateSelection();
                            actions.setVisibility(View.GONE);
                            sources.setVisibility(View.GONE);
                            list.setVisibility(View.INVISIBLE);
                            progress.setVisibility(View.VISIBLE);
                            progress.setIndeterminate(true);
                            note.setText("Comparing the selected previews…");
                            io.execute(() -> compare(api, chosen, purpose));
                        })
                .show();
    }

    private void compare(RiffApi api, List<AlbumIndex.Photo> chosen, String purpose) {
        try {
            org.json.JSONArray frames = new org.json.JSONArray();
            for (AlbumIndex.Photo photo : chosen) {
                if (cancelled) return;
                Bitmap b = sample(Uri.parse(photo.id), 420, new int[2]);
                if (b == null) throw new IOException();
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                try {
                    for (int quality : new int[] {84, 64, 43, 28}) {
                        bytes.reset();
                        if (!b.compress(Bitmap.CompressFormat.JPEG, quality, bytes))
                            throw new IOException();
                        if (bytes.size() <= 320000) break;
                    }
                    if (bytes.size() > 320000) throw new IOException();
                } finally {
                    b.recycle();
                }
                frames.put(
                        "data:image/jpeg;base64,"
                                + android.util.Base64.encodeToString(
                                        bytes.toByteArray(), android.util.Base64.NO_WRAP));
            }
            if (cancelled) return;
            if (!api.valid()) throw new IOException();
            org.json.JSONObject res =
                    api.call(
                            new org.json.JSONObject()
                                    .put("mode", "assistant")
                                    .put("albumReview", true)
                                    .put("quick", purpose.isEmpty())
                                    .put(
                                            "custom",
                                            purpose.isEmpty()
                                                    ? "Pick the best photo to share."
                                                    : purpose)
                                    .put(
                                            "language",
                                            getSharedPreferences("riff", 0)
                                                    .getString("language", "Auto"))
                                    .put("locale", Locale.getDefault().toLanguageTag())
                                    .put("platform", "Album review")
                                    .put("reference", api.reference())
                                    .put("images", frames));
            if (res.has("error")) {
                reviewDone(null, res.optString("error"));
                return;
            }
            int pos = res.optInt("bestFrame", 0) - 1;
            if (pos < 0 || pos >= chosen.size()) {
                reviewDone(
                        null, "Publish the matching Riffli server. Check credits before retrying.");
                return;
            }
            reviewDone(
                    chosen.get(pos),
                    res.getJSONArray("suggestions").getJSONObject(0).getString("text"));
        } catch (Exception e) {
            reviewDone(
                    null,
                    "Comparison interrupted. Check your connection and credits before retrying.");
        }
    }

    private void reviewDone(AlbumIndex.Photo best, String explanation) {
        runOnUiThread(
                () -> {
                    if (cancelled || isFinishing()) return;
                    reviewing = false;
                    progress.setVisibility(View.GONE);
                    list.setVisibility(View.VISIBLE);
                    actions.setVisibility(View.VISIBLE);
                    sources.setVisibility(View.VISIBLE);
                    if (best != null) {
                        selected.clear();
                        selected.add(best.id);
                        shown.clear();
                        shown.add(best);
                        for (AlbumIndex.Photo p : photos) if (!p.id.equals(best.id)) shown.add(p);
                        adapter.notifyDataSetChanged();
                        list.setSelection(0);
                    }
                    note.setText(
                            best == null
                                    ? "Your local selection is unchanged."
                                    : "Selected " + best.name + " for review.");
                    updateSelection();
                    new android.app.AlertDialog.Builder(this)
                            .setTitle(best == null ? "Compare photos" : "AI pick · " + best.name)
                            .setMessage(explanation)
                            .setPositiveButton("Done", null)
                            .show();
                });
    }

    private void share() {
        if (selected.isEmpty()) return;
        if (selected.size() > 100) {
            Toast.makeText(this, "Choose up to 100 photos per share.", Toast.LENGTH_LONG).show();
            return;
        }
        ArrayList<Uri> uris = new ArrayList<>();
        for (String id : selected) uris.add(Uri.parse(id));
        Intent i =
                new Intent(Intent.ACTION_SEND_MULTIPLE)
                        .setType("image/*")
                        .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        ClipData clip = ClipData.newUri(getContentResolver(), "Photos", uris.get(0));
        for (int k = 1; k < uris.size(); k++) clip.addItem(new ClipData.Item(uris.get(k)));
        i.setClipData(clip);
        try {
            startActivity(Intent.createChooser(i, "Share selected photos"));
        } catch (RuntimeException e) {
            Toast.makeText(this, "Could not share. Try fewer photos.", Toast.LENGTH_SHORT).show();
        }
    }

    private class Adapter extends BaseAdapter {
        public int getCount() {
            return shown.size();
        }

        public Object getItem(int index) {
            return shown.get(index);
        }

        public long getItemId(int index) {
            return index;
        }

        public View getView(int index, View old, ViewGroup parent) {
            AlbumIndex.Photo p = shown.get(index);
            LinearLayout row =
                    old == null ? new LinearLayout(AlbumActivity.this) : (LinearLayout) old;
            if (old == null) {
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, dp(7), 0, dp(7));
                ImageView image = new ImageView(AlbumActivity.this);
                image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                row.addView(image, dp(74), dp(74));
                TextView info = label("", 13, true);
                info.setPadding(dp(10), dp(4), dp(4), dp(4));
                row.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
                row.addView(new CheckBox(AlbumActivity.this));
            }
            ImageView image = (ImageView) row.getChildAt(0);
            image.setTag(p.id);
            image.setImageDrawable(null);
            image.setContentDescription("Open " + p.name);
            image.setOnClickListener(v -> open(p.id));
            TextView info = (TextView) row.getChildAt(1);
            info.setText(
                    p.name
                            + "\n"
                            + p.width
                            + " × "
                            + p.height
                            + "   ·   "
                            + Math.round(p.score)
                            + "/100"
                            + (p.keeper != null ? "\n" + p.relation + " of " + p.keeper.name : ""));
            info.setOnClickListener(p.keeper == null ? null : v -> open(p.keeper.id));
            CheckBox box = (CheckBox) row.getChildAt(2);
            box.setContentDescription("Select " + p.name);
            box.setOnCheckedChangeListener(null);
            box.setChecked(selected.contains(p.id));
            box.setOnCheckedChangeListener(
                    (v, checked) -> {
                        if (checked) selected.add(p.id);
                        else selected.remove(p.id);
                        updateSelection();
                    });
            if (!cancelled)
                thumbs.execute(
                        () -> {
                            if (cancelled || !p.id.equals(image.getTag())) return;
                            try {
                                Bitmap b = sample(Uri.parse(p.id), 180, new int[2]);
                                if (b != null)
                                    runOnUiThread(
                                            () -> {
                                                if (!cancelled && p.id.equals(image.getTag()))
                                                    image.setImageBitmap(b);
                                                else b.recycle();
                                            });
                            } catch (Exception ignored) {
                            }
                        });
            return row;
        }
    }
}
