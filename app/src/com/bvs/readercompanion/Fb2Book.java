package com.bvs.readercompanion;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class Fb2Book extends Markup.Sink {
    private final boolean meta;
    private final PictureStore pictures;
    private final List<Block> blocks = new ArrayList<>();
    private final List<TocEntry> toc = new ArrayList<>();
    private final List<String> authors = new ArrayList<>();
    private final ArrayDeque<Integer> containers = new ArrayDeque<>();
    private final Markup.Text paragraph = new Markup.Text();
    private final Markup.Text fieldText = new Markup.Text();
    private String title = "", lang = "", field = "";
    private String first = "", middle = "", last = "";
    private boolean inTitleInfo, inAuthor, inBody, inTitle, inSectionTitle, inCell, cyrillic;
    private int depth, kind, level, bold, italic, ignored;
    /** Where a picture belongs. Its data comes after all the text, only then it is known whether there is a picture. */
    private record Place(String id, boolean inText) {}
    private final Map<Block, Place> places = new IdentityHashMap<>();
    private final Set<String> wanted = new HashSet<>();
    private final List<String> before = new ArrayList<>(), after = new ArrayList<>();
    private String binary = "";

    private Fb2Book(boolean meta, PictureStore pictures) {
        this.meta = meta;
        this.pictures = pictures;
        containers.push(Block.PARAGRAPH);
    }

    static Book read(Reader in, boolean meta, PictureStore pictures) throws IOException {
        Fb2Book book = new Fb2Book(meta, pictures);
        Markup.parse(in, false, book);
        book.flush();
        book.placePictures();
        return new Book(book.title, String.join(", ", book.authors),
                Books.language(book.lang, book.cyrillic), book.blocks, book.toc);
    }

    @Override
    boolean start(String name, String parent, Map<String, String> attrs) {
        if (name.equals("binary")) {
            binary = attrs.getOrDefault("id", "");
            return true;
        }
        if (ignored > 0) {
            ignored++;
            return false;
        }
        if (name.equals("body")) {
            String bodyName = Whitespace.strip(attrs.getOrDefault("name", ""));
            if (bodyName.equalsIgnoreCase("notes") || bodyName.equalsIgnoreCase("comments")) ignored = 1;
            else inBody = true;
            return false;
        }
        if (!inBody) {
            startField(name, parent);
            if (inTitleInfo && name.equals("image") && "coverpage".equals(parent)) image(attrs);
            return false;
        }
        switch (name) {
            case "image" -> image(attrs);
            case "strong" -> bold++;
            case "emphasis" -> italic++;
            case "section" -> {
                flush();
                depth++;
            }
            case "title" -> {
                startBlock(Block.HEADING, Math.max(1, depth));
                inTitle = true;
                inSectionTitle = "section".equals(parent);
            }
            case "p" -> {
                if (inTitle || inCell) paragraph.append(" ", 0);
                else startBlock(containers.peek(), 0);
            }
            case "subtitle" -> startBlock(Block.SUBTITLE, 0);
            case "v" -> startBlock(Block.POEM, 0);
            case "text-author" -> startBlock(containers.peek(), 0);
            case "td", "th" -> {
                startBlock(Block.PARAGRAPH, 0);
                inCell = true;
            }
            case "table" -> startContainer(Block.PARAGRAPH);
            case "poem", "stanza" -> startContainer(Block.POEM);
            case "epigraph" -> startContainer(Block.EPIGRAPH);
            case "cite" -> startContainer(Block.CITE);
            case "empty-line" -> {
                if (inTitle || inCell) paragraph.append(" ", 0);
                else {
                    flush();
                    if (!meta && !emptyLast())
                        blocks.add(new Block(Block.EMPTY, 0, "", new int[0]));
                }
            }
            default -> {}
        }
        return false;
    }

    /** Whether the last text is an empty line. Pictures do not count, or the numbers of the text blocks would change. */
    private boolean emptyLast() {
        for (int i = blocks.size() - 1; i >= 0; i--) {
            if (blocks.get(i).kind != Block.IMAGE) return blocks.get(i).kind == Block.EMPTY;
        }
        return false;
    }

    private void image(Map<String, String> attrs) {
        String id = attrs.getOrDefault("href", "");
        if (meta || pictures == null || !id.startsWith("#")) return;
        id = id.substring(1);
        wanted.add(id);
        (paragraph.isEmpty() ? before : after).add(id);
    }

    @Override
    Markup.Raw raw() {
        return wanted.contains(binary) && !pictures.tried(binary) ? pictures.base64(binary) : null;
    }

    private void addPlaces(List<String> ids, boolean inText) {
        for (String id : ids) {
            Block block = new Block((Picture) null);
            places.put(block, new Place(id, inText));
            blocks.add(block);
        }
        ids.clear();
    }

    /** Puts the pictures in their places, removes the places without one, and moves the contents accordingly. */
    private void placePictures() {
        if (places.isEmpty()) return;
        int[] moved = new int[blocks.size() + 1];
        int count = 0;
        for (int i = 0; i < blocks.size(); i++) {
            moved[i] = count;
            Block block = blocks.get(i);
            Place place = places.get(block);
            if (place != null) {
                Picture picture = pictures.get(place.id);
                if (picture == null || (place.inText && picture.small())) continue;
                block = new Block(picture);
            }
            blocks.set(count++, block);
        }
        blocks.subList(count, blocks.size()).clear();
        toc.replaceAll(entry -> new TocEntry(entry.title, entry.level, moved[entry.block]));
    }

    private void startField(String name, String parent) {
        if (name.equals("title-info") && "description".equals(parent)) inTitleInfo = true;
        if (!inTitleInfo) return;
        if ("title-info".equals(parent)) {
            if (name.equals("author")) {
                inAuthor = true;
                first = middle = last = "";
            } else if (name.equals("book-title") || name.equals("lang")) {
                field = name;
            }
        } else if (inAuthor && "author".equals(parent)
                && (name.equals("first-name") || name.equals("middle-name") || name.equals("last-name"))) {
            field = name;
        }
    }

    @Override
    void end(String name) {
        if (ignored > 0) {
            ignored--;
            return;
        }
        if (!inBody) {
            endField(name);
            return;
        }
        switch (name) {
            case "strong" -> bold--;
            case "emphasis" -> italic--;
            case "section" -> {
                flush();
                depth--;
            }
            case "title" -> {
                flush();
                inTitle = false;
                inSectionTitle = false;
                resetKind();
            }
            case "p" -> {
                if (inTitle || inCell) paragraph.append(" ", 0);
                else endBlock();
            }
            case "subtitle", "v", "text-author" -> endBlock();
            case "td", "th" -> {
                endBlock();
                inCell = false;
            }
            case "table", "poem", "stanza", "epigraph", "cite" -> {
                flush();
                containers.pop();
                resetKind();
            }
            case "body" -> {
                flush();
                inBody = false;
            }
            default -> {}
        }
    }

    private void endField(String name) {
        if (name.equals(field)) {
            String value = fieldText.value();
            switch (name) {
                case "book-title" -> title = value;
                case "lang" -> lang = Books.declaredLanguage(value);
                case "first-name" -> first = value;
                case "middle-name" -> middle = value;
                case "last-name" -> last = value;
                default -> {}
            }
            field = "";
            fieldText.clear();
        }
        if (name.equals("author") && inAuthor) {
            List<String> authorParts = new ArrayList<>(3);
            if (!first.isEmpty()) authorParts.add(first);
            if (!middle.isEmpty()) authorParts.add(middle);
            if (!last.isEmpty()) authorParts.add(last);
            if (!authorParts.isEmpty()) authors.add(String.join(" ", authorParts));
            inAuthor = false;
        }
        if (name.equals("title-info")) inTitleInfo = false;
    }

    @Override
    void text(String value) {
        if (ignored > 0) return;
        if (inBody) {
            if (lang.isEmpty() && !cyrillic) cyrillic = Books.hasCyrillic(value);
            if (!meta) paragraph.append(value, (bold > 0 ? Block.BOLD : 0) | (italic > 0 ? Block.ITALIC : 0));
        } else if (!field.isEmpty()) {
            fieldText.append(value, 0);
        }
    }

    @Override
    boolean done() {
        return meta && !inTitleInfo && (!lang.isEmpty() || cyrillic);
    }

    private void startContainer(int kind) {
        flush();
        containers.push(kind);
        resetKind();
    }

    private void startBlock(int kind, int level) {
        flush();
        this.kind = kind;
        this.level = level;
    }

    private void endBlock() {
        flush();
        resetKind();
    }

    private void resetKind() {
        kind = containers.peek();
        level = 0;
    }

    private void flush() {
        if (paragraph.isEmpty()) {
            addPlaces(before, false);
            return;
        }
        int first = blocks.size();
        addPlaces(before, true);
        Block block = paragraph.block(kind, level);
        if (kind == Block.HEADING && inSectionTitle) toc.add(new TocEntry(block.text, level, first));
        blocks.add(block);
        addPlaces(after, true);
    }
}
