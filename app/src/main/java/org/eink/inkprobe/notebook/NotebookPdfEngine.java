package org.eink.inkprobe.notebook;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.cos.COSArray;
import com.tom_roush.pdfbox.cos.COSDictionary;
import com.tom_roush.pdfbox.cos.COSName;
import com.tom_roush.pdfbox.cos.COSBase;
import com.tom_roush.pdfbox.cos.COSInteger;
import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream;
import com.tom_roush.pdfbox.pdmodel.PDResources;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException;
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState;
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDAction;
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo;
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI;
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionNamed;
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.*;
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.*;
import com.tom_roush.pdfbox.util.Matrix;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.FilterOutputStream;
import java.util.*;

/** PDF backgrounds and navigation, plus lossless source-content / vector-ink composition. */
public final class NotebookPdfEngine {
    private static final int METADATA_CACHE_SIZE = 3;
    private static volatile File scratchDirectory;
    /** One lazy navigation reader; only pages being viewed have their annotations decoded. */
    private static Navigation navigation;
    private static final Map<String, NotebookPdfAsset> metadata =
        new LinkedHashMap<String, NotebookPdfAsset>(4, .75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<String, NotebookPdfAsset> entry) {
                return size() > METADATA_CACHE_SIZE;
            }
        };

    private NotebookPdfEngine() { }

    public static File sourceFile(File directory) { return new File(directory, "source.pdf"); }

    public static void initialize(Context context) {
        PDFBoxResourceLoader.init(context.getApplicationContext());
        scratchDirectory = context.getCacheDir();
    }

    public static NotebookPdfAsset inspect(Context context, File source) throws IOException {
        initialize(context);
        return inspect(source);
    }

    /** The caller initializes the resource loader first when running on Android. */
    static NotebookPdfAsset inspect(File source) throws IOException {
        String key = source.getCanonicalPath() + ':' + source.length() + ':' + source.lastModified();
        synchronized (metadata) {
            NotebookPdfAsset cached = metadata.get(key);
            if (cached != null) return cached;
        }
        NotebookPdfAsset persisted = NotebookPdfMetadata.read(source);
        if (persisted != null) {
            synchronized (metadata) { metadata.put(key, persisted); }
            return persisted;
        }
        try (NotebookPdfReader reader = read(source)) {
            NotebookPdfAsset result = inspect(new Navigation(reader, ""));
            NotebookPdfMetadata.write(source, result);
            synchronized (metadata) { metadata.put(key, result); }
            return result;
        }
    }

    public static List<NotebookPdfAsset.Link> links(Context context, File source, int pdfPage)
            throws IOException {
        initialize(context);
        return links(source, pdfPage);
    }

    static synchronized List<NotebookPdfAsset.Link> links(File source, int pdfPage) throws IOException {
        String key = source.getCanonicalPath() + ':' + source.length() + ':' + source.lastModified();
        if (navigation == null || !key.equals(navigation.key)) {
            if (navigation != null) { navigation.reader.close(); navigation = null; }
            NotebookPdfReader reader = read(source);
            try { navigation = new Navigation(reader, key); }
            catch (IOException | RuntimeException | Error failure) { reader.close(); throw failure; }
        }
        if (pdfPage < 1 || pdfPage > navigation.pages.size()) throw new IOException("The PDF page is unavailable");
        List<NotebookPdfAsset.Link> cached = navigation.links.get(pdfPage);
        if (cached == null) {
            cached = Collections.unmodifiableList(readLinks(navigation, pdfPage));
            navigation.links.put(pdfPage, cached);
        }
        return cached;
    }

    /** Drops the optional reader when an editor is closed; caches never own source content. */
    public static synchronized void closeNavigation() {
        if (navigation != null) try { navigation.reader.close(); }
        catch (IOException ignored) { /* Read-only best-effort resource release. */ }
        finally { navigation = null; }
    }

    /** Bounded bitmap for display only. The bitmap never enters an exported PDF. */
    public static Bitmap render(File source, int pdfPage, int width, int height) throws IOException {
        if (width < 1 || height < 1 || (long) width * height > 16_777_216L)
            throw new IOException("The PDF preview is too large");
        try (ParcelFileDescriptor descriptor = ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(descriptor)) {
            if (pdfPage < 1 || pdfPage > renderer.getPageCount()) throw new IOException("The PDF page is unavailable");
            try (PdfRenderer.Page page = renderer.openPage(pdfPage - 1)) {
                Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                try {
                    bitmap.eraseColor(Color.WHITE);
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    return bitmap;
                } catch (RuntimeException | Error failure) { bitmap.recycle(); throw failure; }
            }
        } catch (SecurityException | IllegalArgumentException failure) {
            throw new IOException("Could not render the PDF page", failure);
        }
    }

    private static PDDocument open(File file) throws IOException {
        try {
            MemoryUsageSetting memory = MemoryUsageSetting.setupMixed(8 * 1024 * 1024);
            if (scratchDirectory != null) memory.setTempDir(scratchDirectory);
            return PDDocument.load(file, memory);
        } catch (InvalidPasswordException failure) {
            throw openingPassword(failure);
        }
    }

    private static NotebookPdfReader read(File file) throws IOException {
        try { return NotebookPdfReader.open(file, scratchDirectory); }
        catch (InvalidPasswordException failure) { throw openingPassword(failure); }
    }

    private static IOException openingPassword(InvalidPasswordException failure) {
        return new IOException("This PDF requires a password to open. Import a copy with its opening password removed.", failure);
    }

    /** Extract just the held page on the optional reading worker, never on the ink writer. */
    static NotebookPdfText text(File source,int number)throws IOException{
        try(NotebookPdfReader reader=read(source)){
            PDDocument document=reader.pdf();
            if(number<1||number>document.getNumberOfPages())throw new IOException("The PDF page is unavailable");
            PDPage page=document.getPage(number-1);reader.pageText(page);PDRectangle crop=page.getCropBox();
            int rotation=((page.getRotation()%360)+360)%360;
            final float width=rotation==90||rotation==270?crop.getHeight():crop.getWidth();
            final float height=rotation==90||rotation==270?crop.getWidth():crop.getHeight();
            List<NotebookPdfText.Word> words=new ArrayList<>();
            com.tom_roush.pdfbox.text.PDFTextStripper stripper=new com.tom_roush.pdfbox.text.PDFTextStripper(){
                int glyphCount;
                @Override protected void writeString(String text,List<com.tom_roush.pdfbox.text.TextPosition> positions)throws IOException{
                    if((glyphCount+=positions.size())>100_000)throw new IOException("This PDF page has too much text to select");
                    List<NotebookPdfText.Glyph> glyphs=new ArrayList<>();
                    for(com.tom_roush.pdfbox.text.TextPosition p:positions){
                        if(p.getUnicode()==null||p.getUnicode().isEmpty())continue;
                        double angle=Math.toRadians(rotation)-Math.atan2(p.getTextMatrix().getShearY(),p.getTextMatrix().getScaleX());
                        float dx=(float)Math.cos(angle),dy=(float)Math.sin(angle);
                        com.tom_roush.pdfbox.pdmodel.font.PDFontDescriptor descriptor=p.getFont().getFontDescriptor();
                        float ascent=descriptor==null?.8f:Math.max(.35f,Math.min(1.2f,descriptor.getAscent()/1000));
                        float descent=descriptor==null?.2f:Math.max(0,Math.min(.5f,-descriptor.getDescent()/1000));
                        float advance=p.getWidthDirAdj(),rise=Math.max(p.getHeightDir(),p.getYScale()*ascent),drop=p.getYScale()*descent;
                        float x=p.getX(),y=p.getY(),l=x,t=y,r=x,b=y;
                        for(int i=0;i<4;i++){
                            float px=x+((i&1)!=0?dx*advance:0)+dy*((i&2)!=0?rise:-drop);
                            float py=y+((i&1)!=0?dy*advance:0)-dx*((i&2)!=0?rise:-drop);
                            l=Math.min(l,px);r=Math.max(r,px);t=Math.min(t,py);b=Math.max(b,py);
                        }
                        // A PDF run can jump across a gutter without a space.
                        if(!glyphs.isEmpty()){
                            NotebookPdfText.Glyph prev=glyphs.get(glyphs.size()-1);
                            float gap=Math.max(l-prev.right*width,prev.left*width-r);
                            if(gap>Math.max(1,rise*.9f)){
                                NotebookPdfText.append(words,glyphs);
                                glyphs.clear();
                            }
                        }
                        glyphs.add(new NotebookPdfText.Glyph(p.getUnicode(),l/width,t/height,r/width,b/height));
                    }
                    NotebookPdfText.append(words,glyphs);
                }
            };
            stripper.setStartPage(number);stripper.setEndPage(number);stripper.setSortByPosition(true);
            stripper.setShouldSeparateByBeads(false);
            stripper.writeText(document,new java.io.Writer(){public void write(char[] c,int off,int len){}public void flush(){}public void close(){}});
            return NotebookPdfLayout.order(words,width,height,rotation);
        }
    }

    private static final class Navigation {
        final NotebookPdfReader reader;
        final PDDocument document;
        final String key;
        final List<PDPage> pages = new ArrayList<>();
        final Map<COSDictionary, Integer> pageNumbers = new IdentityHashMap<>();
        final Map<Integer, List<NotebookPdfAsset.Link>> links =
            new LinkedHashMap<Integer, List<NotebookPdfAsset.Link>>(16, .75f, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<Integer, List<NotebookPdfAsset.Link>> e) {
                    return size() > 12;
                }
            };
        Navigation(PDDocument document) throws IOException { this(document, null, ""); }
        Navigation(NotebookPdfReader reader, String key) throws IOException { this(reader.pdf(), reader, key); }
        private Navigation(PDDocument document, NotebookPdfReader reader, String key) throws IOException {
            this.document = document; this.reader = reader; this.key = key;
            int count = document.getNumberOfPages();
            if (count < 1 || count > NotebookIndex.MAX_PAGES) throw new IOException("The PDF has an unsupported page count");
            for (PDPage page : document.getPages()) {
                pageNumbers.put(page.getCOSObject(), pages.size()); pages.add(page);
            }
        }
    }

    private static NotebookPdfAsset inspect(Navigation navigation) throws IOException {
        PDDocument document = navigation.document;
        int count = navigation.pages.size();
        if (count < 1 || count > NotebookIndex.MAX_PAGES) throw new IOException("The PDF has an unsupported page count");
        List<NotebookPdfAsset.Page> pages = new ArrayList<>(count);
        for (PDPage page : navigation.pages) {
            PDRectangle crop = page.getCropBox();
            if (!(crop.getWidth() > 0) || !(crop.getHeight() > 0)
                    || !Float.isFinite(crop.getWidth()) || !Float.isFinite(crop.getHeight())
                    || !Float.isFinite(crop.getLowerLeftX()) || !Float.isFinite(crop.getLowerLeftY())
                    || !Float.isFinite(crop.getUpperRightX()) || !Float.isFinite(crop.getUpperRightY()))
                throw new IOException("The PDF contains an invalid page size");
            boolean sideways = rotation(page) % 180 != 0;
            int width = dimension((sideways ? crop.getHeight() : crop.getWidth()) * 2),
                height = dimension((sideways ? crop.getWidth() : crop.getHeight()) * 2);
            pages.add(new NotebookPdfAsset.Page(width, height));
        }
        List<NotebookPdfAsset.Heading> headings = new ArrayList<>();
        PDDocumentOutline outline = document.getDocumentCatalog().getDocumentOutline();
        if (outline != null) readOutline(navigation, outline.getFirstChild(), 0, headings,
            Collections.newSetFromMap(new IdentityHashMap<COSDictionary, Boolean>()));
        String title = document.getDocumentInformation().getTitle();
        if (title != null && title.length() > NotebookOutline.MAX_TITLE_LENGTH)
            title = title.substring(0, NotebookOutline.MAX_TITLE_LENGTH);
        return new NotebookPdfAsset(title == null ? "" : title.trim(), pages, headings);
    }

    private static List<NotebookPdfAsset.Link> readLinks(Navigation navigation, int pageNumber) throws IOException {
        PDDocument document = navigation.document;
        PDPage page = navigation.pages.get(pageNumber - 1);
        if (navigation.reader != null) navigation.reader.pageLinks(page);
        List<NotebookPdfAsset.Link> links = new ArrayList<>();
        COSBase value = page.getCOSObject().getDictionaryObject(COSName.ANNOTS);
        if (!(value instanceof COSArray)) return links;
        COSArray annotations = (COSArray) value;
        for (int i = 0; i < annotations.size(); i++) {
            try {
                COSBase item = annotations.getObject(i);
                if (!(item instanceof COSDictionary)
                        || !"Link".equals(((COSDictionary) item).getNameAsString(COSName.SUBTYPE))) continue;
                PDAnnotationLink link = new PDAnnotationLink((COSDictionary) item);
                PDRectangle box = link.getRectangle();
                if (box == null) continue;
                PDAction action = link.getAction();
                String uri = action instanceof PDActionURI ? ((PDActionURI) action).getURI() : null;
                if (uri != null && document.getDocumentCatalog().getURI() != null) {
                    String base = document.getDocumentCatalog().getURI().getBase();
                    if (base != null) try { uri = new java.net.URI(base).resolve(uri).toString(); }
                        catch (java.net.URISyntaxException | IllegalArgumentException ignored) { }
                }
                Destination destination = action instanceof PDActionNamed
                    ? namedDestination(document, (PDActionNamed) action, pageNumber)
                    : destination(navigation, action instanceof PDActionGoTo
                        ? ((PDActionGoTo) action).getDestination() : link.getDestination());
                if ((uri == null || uri.trim().isEmpty()) && destination == null) continue;
                float[] a = displayPoint(page, box.getLowerLeftX(), box.getLowerLeftY()),
                    b = displayPoint(page, box.getUpperRightX(), box.getUpperRightY());
                if (!Float.isFinite(a[0]) || !Float.isFinite(a[1]) || !Float.isFinite(b[0]) || !Float.isFinite(b[1])) continue;
                float left = unit(Math.min(a[0], b[0])), top = unit(Math.min(a[1], b[1])),
                    right = unit(Math.max(a[0], b[0])), bottom = unit(Math.max(a[1], b[1]));
                if (!(left < right) || !(top < bottom)) continue;
                links.add(new NotebookPdfAsset.Link(left, top, right, bottom,
                    destination == null ? 0 : destination.page, destination == null ? 0 : destination.fraction, uri));
            } catch (IOException | RuntimeException malformedLink) {
                // A broken source annotation is retained for export; other links remain usable.
            }
        }
        return links;
    }

    private static int dimension(float size) throws IOException {
        if (!Float.isFinite(size) || size < 1 || size > NotebookStore.MAX_DIMENSION)
            throw new IOException("The PDF contains an unsupported page size");
        return Math.max(1, Math.round(size));
    }

    private static void readOutline(Navigation navigation, PDOutlineItem item, int depth,
            List<NotebookPdfAsset.Heading> entries, Set<COSDictionary> visited) throws IOException {
        while (item != null && entries.size() < NotebookOutline.MAX_ENTRIES && visited.size() < 50000) {
            if (!visited.add(item.getCOSObject())) return;
            PDAction action = item.getAction();
            Destination target = null;
            try { target = destination(navigation, action instanceof PDActionGoTo
                ? ((PDActionGoTo) action).getDestination() : item.getDestination()); }
            catch (IOException | IllegalArgumentException malformedDestination) { }
            String title = item.getTitle();
            if (target != null && title != null && !title.trim().isEmpty()) {
                title = title.trim().replace("\0", "");
                if (title.length() > NotebookOutline.MAX_TITLE_LENGTH)
                    title = title.substring(0, NotebookOutline.MAX_TITLE_LENGTH);
                if (!title.trim().isEmpty())
                    entries.add(new NotebookPdfAsset.Heading(title, target.page, depth, target.fraction));
            }
            if (depth < NotebookOutline.MAX_DEPTH)
                readOutline(navigation, item.getFirstChild(), depth + 1, entries, visited);
            item = item.getNextSibling();
        }
    }

    private static final class Destination {
        final int page; final double fraction;
        Destination(int page, double fraction) { this.page = page; this.fraction = fraction; }
    }

    private static Destination namedDestination(PDDocument document, PDActionNamed action, int current) {
        switch (action.getN() == null ? "" : action.getN()) {
            case "FirstPage": return new Destination(1, 0);
            case "LastPage": return new Destination(document.getNumberOfPages(), 0);
            case "NextPage": return new Destination(Math.min(document.getNumberOfPages(), current + 1), 0);
            case "PrevPage": return new Destination(Math.max(1, current - 1), 0);
            default: return null;
        }
    }

    private static Destination destination(Navigation navigation, PDDestination destination) throws IOException {
        PDDocument document = navigation.document;
        if (destination instanceof PDNamedDestination)
            destination = document.getDocumentCatalog().findNamedDestinationPage((PDNamedDestination) destination);
        if (!(destination instanceof PDPageDestination)) return null;
        PDPageDestination target = (PDPageDestination) destination;
        Integer resolved = target.getPage() == null ? target.getPageNumber()
            : navigation.pageNumbers.get(target.getPage().getCOSObject());
        int number = resolved == null ? -1 : resolved;
        if (number < 0 || number >= document.getNumberOfPages()) return null;
        PDPage page = navigation.pages.get(number);
        float left = page.getCropBox().getLowerLeftX(), top = page.getCropBox().getUpperRightY();
        boolean explicit = false;
        if (target instanceof PDPageXYZDestination) {
            PDPageXYZDestination xyz = (PDPageXYZDestination) target;
            if (xyz.getLeft() != -1) left = xyz.getLeft();
            if (xyz.getTop() != -1) top = xyz.getTop();
            explicit = xyz.getLeft() != -1 || xyz.getTop() != -1;
        } else if (target instanceof PDPageFitWidthDestination) {
            int value = ((PDPageFitWidthDestination) target).getTop();
            if (value != -1) { top = value; explicit = true; }
        } else if (target instanceof PDPageFitRectangleDestination) {
            PDPageFitRectangleDestination rectangle = (PDPageFitRectangleDestination) target;
            left = rectangle.getLeft(); top = rectangle.getTop(); explicit = true;
        } else if (target instanceof PDPageFitHeightDestination) {
            int value = ((PDPageFitHeightDestination) target).getLeft();
            if (value != -1) { left = value; explicit = true; }
        }
        double fraction = explicit ? displayPoint(page, left, top)[1] : 0;
        return new Destination(number + 1, Math.max(0, Math.min(Math.nextDown(1.0), fraction)));
    }

    private static int rotation(PDPage page) { return ((page.getRotation() % 360) + 360) % 360; }

    private static float[] displayPoint(PDPage page, float x, float y) {
        PDRectangle crop = page.getCropBox();
        float u = (x - crop.getLowerLeftX()) / crop.getWidth(),
            v = (y - crop.getLowerLeftY()) / crop.getHeight();
        switch (rotation(page)) {
            case 90: return new float[] { v, u };
            case 180: return new float[] { 1 - u, v };
            case 270: return new float[] { 1 - v, 1 - u };
            default: return new float[] { u, 1 - v };
        }
    }

    private static float unit(float value) { return Math.max(0, Math.min(1, value)); }

    /** Preserve the complete original object graph and add vector content streams on its pages. */
    static void write(OutputStream output, File original, String name, int count,
            NotebookPdf.PageSource source, NotebookPdf.Progress progress, NotebookPdf.OutlineSource ink,
            List<NotebookOutline.Entry> outline) throws IOException {
        if (output == null || source == null || ink == null || name == null
                || count < 1 || count > NotebookIndex.MAX_PAGES) throw new IOException("Invalid PDF export request");
        if (original == null) {
            writeNew(output, name, count, number -> {
                NotebookPage page = source.page(number);
                if (page != null && page.pdfPage > 0) throw new IOException("The original PDF source is unavailable");
                return page;
            }, progress, ink, outline);
            return;
        }
        try (PDDocument document = open(original)) {
            // Empty opening passwords are readable. Export our annotated working copy without
            // reapplying the source's owner-password encryption; the original stays untouched.
            if (document.isEncrypted()) document.setAllSecurityToBeRemoved(true);
            NotebookPdfAsset originalMetadata = inspect(new Navigation(document));
            List<PDPage> originalPages = new ArrayList<>();
            for (PDPage page : document.getPages()) {
                // Freeze inherited values before replacing the page tree or detaching a page.
                page.setMediaBox(page.getMediaBox()); page.setCropBox(page.getCropBox());
                page.setRotation(page.getRotation());
                if (page.getResources() != null) page.setResources(page.getResources());
                originalPages.add(page);
            }
            List<NotebookPage> pages = new ArrayList<>(count);
            Set<Integer> used = new HashSet<>();
            List<PDPage> outputPages = new ArrayList<>(count);
            for (int i = 1; i <= count; i++) {
                NotebookPage page = source.page(i);
                if (page == null || !page.isInitialized()) throw new IOException("The notebook page is unavailable");
                pages.add(page.withStrokes(Collections.emptyList()).withFigures(Collections.emptyList()));
                if (page.pdfPage > 0) {
                    if (page.pdfPage > originalPages.size()) throw new IOException("The original PDF page is unavailable");
                    PDPage originalPage = originalPages.get(page.pdfPage - 1);
                    outputPages.add(used.add(page.pdfPage) ? originalPage : duplicate(originalPage));
                } else outputPages.add(blankPage(page));
            }
            boolean sameOrder = outputPages.size() == originalPages.size();
            if (sameOrder) for (int i = 0; i < outputPages.size(); i++)
                if (outputPages.get(i) != originalPages.get(i)) { sameOrder = false; break; }
            if (!sameOrder) {
                normalizeDestinations(document, originalPages);
                while (document.getNumberOfPages() > 0) document.removePage(0);
                for (PDPage page : outputPages) document.addPage(page);
            }
            for (int i = 0; i < pages.size(); i++) {
                NotebookPage page = source.page(i + 1);
                appendInk(document, outputPages.get(i), page, page.pdfPage == 0, ink);
                if (progress != null) progress.pageExported(i + 1, count);
            }
            if (!unchangedOutline(originalMetadata.outline, originalPages, pages, outputPages, outline))
                setOutline(document, pages, outputPages, outline);
            save(document, output);
        }
    }

    private static PDPage duplicate(PDPage original) throws IOException {
        PDPage result = new PDPage(new COSDictionary(original.getCOSObject()));
        // Independent annotation dictionaries keep each duplicate's /P reference correct.
        COSBase originalAnnotations = original.getCOSObject().getDictionaryObject(COSName.ANNOTS);
        if (originalAnnotations instanceof COSArray) {
            COSArray source = (COSArray) originalAnnotations, annotations = new COSArray();
            for (int i = 0; i < source.size(); i++) {
                COSBase annotation = source.getObject(i);
                if (annotation instanceof COSDictionary) {
                    COSDictionary copy = new COSDictionary((COSDictionary) annotation);
                    copy.setItem(COSName.P, result); annotations.add(copy);
                } else annotations.add(source.get(i)); // Preserve even unsupported/malformed source entries.
            }
            result.getCOSObject().setItem(COSName.ANNOTS, annotations);
        }
        return result;
    }

    /** Numeric local destinations must keep targeting their original page after reordering. */
    private static void normalizeDestinations(PDDocument document, List<PDPage> pages) {
        COSDictionary catalog = document.getDocumentCatalog().getCOSObject();
        normalizeDestinationValue(catalog.getDictionaryObject(COSName.OPEN_ACTION), pages);
        normalizeActionGraph(catalog, pages, identitySet(), 0);
        COSDictionary names = catalog.getCOSDictionary(COSName.NAMES);
        if (names != null) normalizeDestinationTree(names.getCOSDictionary(COSName.DESTS), pages, identitySet(), 0);
        COSDictionary legacy = catalog.getCOSDictionary(COSName.DESTS);
        if (legacy != null) for (COSName key : new ArrayList<>(legacy.keySet()))
            normalizeDestinationValue(legacy.getDictionaryObject(key), pages);
        normalizeOutlineTree(catalog.getCOSDictionary(COSName.OUTLINES), pages, identitySet(), 0);
    }

    private static Set<COSBase> identitySet() {
        return Collections.newSetFromMap(new IdentityHashMap<COSBase, Boolean>());
    }

    /** Only known action and link dictionaries are interpreted; arbitrary PDF metadata is untouched. */
    private static void normalizeActionGraph(COSBase object, List<PDPage> pages, Set<COSBase> seen, int depth) {
        if (object == null || depth > 256 || !seen.add(object)) return;
        if (object instanceof COSDictionary) {
            COSDictionary dictionary = (COSDictionary) object;
            if ("GoTo".equals(dictionary.getNameAsString(COSName.S)))
                normalizeDestinationValue(dictionary.getDictionaryObject(COSName.D), pages);
            if ("Link".equals(dictionary.getNameAsString(COSName.SUBTYPE)))
                normalizeDestinationValue(dictionary.getDictionaryObject(COSName.DEST), pages);
            for (COSName key : new ArrayList<>(dictionary.keySet()))
                normalizeActionGraph(dictionary.getDictionaryObject(key), pages, seen, depth + 1);
        } else if (object instanceof COSArray) {
            COSArray array = (COSArray) object;
            for (int i = 0; i < array.size(); i++) normalizeActionGraph(array.getObject(i), pages, seen, depth + 1);
        }
    }

    private static void normalizeOutlineTree(COSDictionary node, List<PDPage> pages, Set<COSBase> seen, int depth) {
        while (node != null && depth <= 256 && seen.add(node)) {
            normalizeDestinationValue(node.getDictionaryObject(COSName.DEST), pages);
            normalizeOutlineTree(node.getCOSDictionary(COSName.FIRST), pages, seen, depth + 1);
            node = node.getCOSDictionary(COSName.NEXT);
        }
    }

    private static void normalizeDestinationTree(COSDictionary node, List<PDPage> pages, Set<COSBase> seen, int depth) {
        if (node == null || depth > 256 || !seen.add(node)) return;
        COSArray names = node.getCOSArray(COSName.NAMES), children = node.getCOSArray(COSName.KIDS);
        if (names != null) for (int i = 1; i < names.size(); i += 2) normalizeDestinationValue(names.getObject(i), pages);
        if (children != null) for (int i = 0; i < children.size(); i++) {
            COSBase child = children.getObject(i);
            if (child instanceof COSDictionary) normalizeDestinationTree((COSDictionary) child, pages, seen, depth + 1);
        }
    }

    private static void normalizeDestinationValue(COSBase value, List<PDPage> pages) {
        if (value instanceof COSDictionary) value = ((COSDictionary) value).getDictionaryObject(COSName.D);
        if (!(value instanceof COSArray)) return;
        COSArray array = (COSArray) value;
        if (array.size() < 2 || !(array.getObject(0) instanceof COSInteger) || !(array.getObject(1) instanceof COSName)) return;
        String type = ((COSName) array.getObject(1)).getName();
        if (!Arrays.asList("XYZ", "Fit", "FitH", "FitV", "FitR", "FitB", "FitBH", "FitBV").contains(type)) return;
        int page = ((COSInteger) array.getObject(0)).intValue();
        if (page >= 0 && page < pages.size()) array.set(0, pages.get(page).getCOSObject());
    }

    private static PDPage blankPage(NotebookPage page) {
        float width = page.paperSize != null ? (float) page.paperSize.pdfWidth() : 595.2756f;
        float height = page.paperSize != null ? (float) page.paperSize.pdfHeight()
            : Math.min(14400, width / page.width * page.height);
        if (page.paperSize == null && height == 14400) width = height / page.height * page.width;
        return new PDPage(new PDRectangle(width, height));
    }

    private static Matrix pageTransform(PDPage pdf, NotebookPage page) {
        PDRectangle box = pdf.getCropBox();
        float w = box.getWidth(), h = box.getHeight();
        switch (rotation(pdf)) {
            case 90: return new Matrix(0, h / page.width, w / page.height, 0, box.getLowerLeftX(), box.getLowerLeftY());
            case 180: return new Matrix(-w / page.width, 0, 0, h / page.height, box.getUpperRightX(), box.getLowerLeftY());
            case 270: return new Matrix(0, -h / page.width, -w / page.height, 0, box.getUpperRightX(), box.getUpperRightY());
            default: return new Matrix(w / page.width, 0, 0, -h / page.height, box.getLowerLeftX(), box.getUpperRightY());
        }
    }

    private static void appendMarkdown(PDDocument document, PDPageContentStream stream, NotebookFigure figure) throws IOException {
        MemoryUsageSetting memory = MemoryUsageSetting.setupMixed(8L * 1024 * 1024);
        if (scratchDirectory != null) memory.setTempDir(scratchDirectory);
        try (PDDocument source = PDDocument.load(new java.io.ByteArrayInputStream(figure.markdown.appearance()), memory)) {
            if (source.getNumberOfPages() != 1) throw new IOException("Markdown appearance must have one page");
            PDPage page = source.getPage(0); PDRectangle bounds = page.getMediaBox();
            float w = bounds.getWidth(), h = bounds.getHeight();
            if (page.getRotation() != 0 || bounds.getLowerLeftX() != 0 || bounds.getLowerLeftY() != 0
                    || !Float.isFinite(w) || !Float.isFinite(h) || w <= 0 || h <= 0 || w > 32768 || h > 32768)
                throw new IOException("Invalid Markdown vector appearance");
            com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject form =
                new com.tom_roush.pdfbox.multipdf.LayerUtility(document).importPageAsForm(source, 0);
            float c = figure.cosine(), s = figure.sine();
            stream.saveGraphicsState();
            stream.transform(new Matrix(figure.width*c/w, figure.width*s/w, figure.height*s/h, -figure.height*c/h,
                figure.centerX()-figure.width*c/2-figure.height*s/2, figure.centerY()-figure.width*s/2+figure.height*c/2));
            stream.drawForm(form); stream.restoreGraphicsState();
        }
    }

    private static void appendInk(PDDocument document, PDPage target, NotebookPage page,
            boolean paper, NotebookPdf.OutlineSource outlines) throws IOException {
        if (!paper && page.strokes.isEmpty() && page.figures.isEmpty()) return;
        COSArray contents = target.getCOSObject().getCOSArray(COSName.CONTENTS);
        if (contents != null) {
            COSArray copy = new COSArray(); copy.addAll(contents);
            target.getCOSObject().setItem(COSName.CONTENTS, copy);
        }
        // Adding an ExtGState must not mutate a resource dictionary shared by source pages.
        PDResources resources = target.getResources();
        COSDictionary independent = resources == null ? new COSDictionary() : new COSDictionary(resources.getCOSObject());
        for (COSName key : new ArrayList<>(independent.keySet())) {
            COSBase value = independent.getDictionaryObject(key);
            if (value instanceof COSDictionary) independent.setItem(key, new COSDictionary((COSDictionary) value));
        }
        target.setResources(new PDResources(independent));
        try (PDPageContentStream stream = new PDPageContentStream(document, target,
                PDPageContentStream.AppendMode.APPEND, true, true)) {
            stream.saveGraphicsState(); stream.transform(pageTransform(target, page));
            stream.addRect(0, 0, page.width, page.height); stream.clip();
            if (paper) {
                stream.setNonStrokingColor(255, 255, 255);
                stream.addRect(0, 0, page.width, page.height); stream.fill();
                if (page.template != NotebookPage.Template.BLANK) {
                    int color = page.template.color;
                    stream.setNonStrokingColor((color >>> 16) & 255, (color >>> 8) & 255, color & 255);
                    page.template.draw(page.width, page.height, 1, (left, top, right, bottom) ->
                        stream.addRect(left, top, right - left, bottom - top));
                    stream.fill();
                }
            }
            for (NotebookFigure figure : page.figures) {
                if (figure.markdown != null) {
                    appendMarkdown(document, stream, figure);
                    continue;
                }
                com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject image =
                    com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject.createFromByteArray(document, figure.png(), "figure.png");
                // Page coordinates point downward; undo that reflection for the image pixels.
                float c = figure.cosine(), s = figure.sine();
                stream.drawImage(image, new Matrix(figure.width * c, figure.width * s, figure.height * s, -figure.height * c,
                    figure.centerX() - figure.width * c / 2 - figure.height * s / 2,
                    figure.centerY() - figure.width * s / 2 + figure.height * c / 2));
            }
            Map<Integer, PDExtendedGraphicsState> alphas = new HashMap<>();
            for (NotebookPage.Stroke stroke : page.strokes) {
                NotebookStrokeOutline shape = outlines.outline(stroke);
                if (shape == null) throw new IOException("Missing vector handwriting outline");
                int alpha = stroke.color >>> 24;
                PDExtendedGraphicsState state = alphas.get(alpha);
                if (state == null) {
                    state = new PDExtendedGraphicsState(); state.setNonStrokingAlphaConstant(alpha / 255f);
                    alphas.put(alpha, state);
                }
                stream.setGraphicsStateParameters(state);
                stream.setNonStrokingColor((stroke.color >>> 16) & 255, (stroke.color >>> 8) & 255, stroke.color & 255);
                shape.writeTo(new NotebookStrokeOutline.Sink() {
                    @Override public void moveTo(float x, float y) throws IOException { stream.moveTo(x, y); }
                    @Override public void lineTo(float x, float y) throws IOException { stream.lineTo(x, y); }
                    @Override public void close() throws IOException { stream.closePath(); }
                });
                if (shape.evenOdd) stream.fillEvenOdd(); else stream.fill();
            }
            stream.restoreGraphicsState();
        }
    }

    private static boolean unchangedOutline(List<NotebookPdfAsset.Heading> imported, List<PDPage> originals,
            List<NotebookPage> pages, List<PDPage> pdfPages, List<NotebookOutline.Entry> entries) {
        if (entries == null || imported.size() != entries.size()) return false;
        Map<UUID, Integer> sources = new HashMap<>();
        Map<UUID, PDPage> targets = new HashMap<>();
        for (int i = 0; i < pages.size(); i++) {
            NotebookPage page = pages.get(i); sources.put(page.id, page.pdfPage); targets.put(page.id, pdfPages.get(i));
        }
        for (int i = 0; i < imported.size(); i++) {
            NotebookPdfAsset.Heading a = imported.get(i); NotebookOutline.Entry b = entries.get(i);
            if (!a.title.equals(b.title) || a.depth != b.depth || !Objects.equals(sources.get(b.pageId), a.pdfPage)
                    || targets.get(b.pageId) != originals.get(a.pdfPage - 1)
                    || Math.abs(a.fraction - b.fraction) > .000001) return false;
        }
        return true;
    }

    private static void setOutline(PDDocument document, List<NotebookPage> pages,
            List<PDPage> pdfPages, List<NotebookOutline.Entry> entries) {
        if (entries == null) return;
        PDDocumentOutline outline = new PDDocumentOutline();
        Map<UUID, PDPage> targets = new HashMap<>();
        for (int i = 0; i < pages.size(); i++) targets.put(pages.get(i).id, pdfPages.get(i));
        List<PDOutlineNode> ancestors = new ArrayList<>(); ancestors.add(outline);
        for (NotebookOutline.Entry entry : entries) {
            PDPage page = targets.get(entry.pageId);
            if (page == null) continue;
            int depth = Math.min(entry.depth, ancestors.size() - 1);
            while (ancestors.size() > depth + 1) ancestors.remove(ancestors.size() - 1);
            PDOutlineItem item = new PDOutlineItem(); item.setTitle(entry.title);
            PDPageXYZDestination destination = new PDPageXYZDestination(); destination.setPage(page);
            PDRectangle crop = page.getCropBox();
            // Convert the top-left logical view point back to the rotated PDF's user space.
            double f = entry.fraction;
            switch (rotation(page)) {
                case 90:
                    destination.setLeft(Math.round((float) (crop.getLowerLeftX() + f * crop.getWidth())));
                    destination.setTop(Math.round(crop.getLowerLeftY())); break;
                case 180:
                    destination.setLeft(Math.round(crop.getUpperRightX()));
                    destination.setTop(Math.round((float) (crop.getLowerLeftY() + f * crop.getHeight()))); break;
                case 270:
                    destination.setLeft(Math.round((float) (crop.getUpperRightX() - f * crop.getWidth())));
                    destination.setTop(Math.round(crop.getUpperRightY())); break;
                default:
                    destination.setLeft(Math.round(crop.getLowerLeftX()));
                    destination.setTop(Math.round((float) (crop.getUpperRightY() - f * crop.getHeight())));
            }
            destination.setZoom(0); item.setDestination(destination);
            ancestors.get(depth).addLast(item); ancestors.add(item);
        }
        document.getDocumentCatalog().setDocumentOutline(outline);
    }

    /** Compose paper, figures and vector ink in order, spilling PDF streams to disk after 16 MiB. */
    private static void writeNew(OutputStream output, String name, int count, NotebookPdf.PageSource source,
            NotebookPdf.Progress progress, NotebookPdf.OutlineSource ink, List<NotebookOutline.Entry> outline)
            throws IOException {
        try (PDDocument document = new PDDocument(MemoryUsageSetting.setupMixed(16L * 1024 * 1024).setTempDir(scratchDirectory))) {
            List<NotebookPage> pages = new ArrayList<>(count);
            List<PDPage> pdfPages = new ArrayList<>(count);
            document.getDocumentInformation().setTitle(name);
            document.getDocumentInformation().setCreator("Scriflow");
            for (int number = 1; number <= count; number++) {
                NotebookPage page = source.page(number);
                if (page == null || !page.isInitialized()) throw new IOException("The notebook page is unavailable");
                PDPage target = blankPage(page); document.addPage(target);
                appendInk(document, target, page, true, ink);
                pages.add(page.withStrokes(Collections.emptyList()).withFigures(Collections.emptyList()));
                pdfPages.add(target);
                if (progress != null) progress.pageExported(number, count);
            }
            setOutline(document, pages, pdfPages, outline); save(document, output);
        }
    }

    /** PDFBox closes its destination. The caller still owns flush, fsync, and final publication. */
    private static void save(PDDocument document, OutputStream output) throws IOException {
        document.save(new FilterOutputStream(output) {
            @Override public void write(byte[] bytes, int offset, int length) throws IOException {
                out.write(bytes, offset, length);
            }
            @Override public void close() throws IOException { flush(); }
        });
    }
}
