package pcp.report;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Minimal writer for Word (.docx, Office Open XML) documents using only the
 * JDK (java.util.zip). A .docx file is a ZIP archive of XML parts; this class
 * writes the parts needed for headings, paragraphs with inline formatting,
 * bullet and numbered lists, code blocks, tables, PNG images and a footer
 * with page numbers.
 *
 * <p>Inline markup accepted by every text argument:
 * {@code **bold**}, {@code *italic*}, {@code `code`}, {@code _{subscript}},
 * {@code ^{superscript}}.
 */
public final class Docx {
    private final StringBuilder body = new StringBuilder();
    private final List<byte[]> images = new ArrayList<>();
    private int numberedLists = 0;
    private int drawingId = 1;
    private final String title;

    /** A4 page, 2 cm margins; text width in twips (1/20 pt). */
    public static final int TEXT_WIDTH = 11906 - 2 * 1134;

    public Docx(String title) {
        this.title = title;
    }

    // ================================================================ inline
    static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** Convert inline markup to a sequence of w:r runs. */
    static String runs(String text, String baseProps) {
        StringBuilder out = new StringBuilder();
        StringBuilder buf = new StringBuilder();
        boolean bold = false, italic = false, code = false;
        String vert = null;
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (code && c != '`') {
                buf.append(c);
                i++;
                continue;
            }
            String next2 = i + 1 < text.length() ? text.substring(i, i + 2) : "";
            if (next2.equals("**")) {
                flush(out, buf, bold, italic, code, vert, baseProps);
                bold = !bold;
                i += 2;
            } else if (c == '*') {
                flush(out, buf, bold, italic, code, vert, baseProps);
                italic = !italic;
                i++;
            } else if (c == '`') {
                flush(out, buf, bold, italic, code, vert, baseProps);
                code = !code;
                i++;
            } else if (vert == null && (next2.equals("_{") || next2.equals("^{"))) {
                flush(out, buf, bold, italic, code, vert, baseProps);
                vert = c == '_' ? "subscript" : "superscript";
                i += 2;
            } else if (vert != null && c == '}') {
                flush(out, buf, bold, italic, code, vert, baseProps);
                vert = null;
                i++;
            } else {
                buf.append(c);
                i++;
            }
        }
        flush(out, buf, bold, italic, code, vert, baseProps);
        return out.toString();
    }

    private static void flush(StringBuilder out, StringBuilder buf, boolean bold, boolean italic,
                              boolean code, String vert, String baseProps) {
        if (buf.length() == 0) {
            return;
        }
        StringBuilder rpr = new StringBuilder();
        if (code) {
            rpr.append("<w:rFonts w:ascii=\"Consolas\" w:hAnsi=\"Consolas\" w:cs=\"Consolas\"/>");
        }
        if (bold) {
            rpr.append("<w:b/>");
        }
        if (italic) {
            rpr.append("<w:i/>");
        }
        if (code) {
            rpr.append("<w:sz w:val=\"19\"/><w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"F1F1F1\"/>");
        }
        if (vert != null) {
            rpr.append("<w:vertAlign w:val=\"").append(vert).append("\"/>");
        }
        rpr.append(baseProps == null ? "" : baseProps);
        out.append("<w:r>");
        if (rpr.length() > 0) {
            out.append("<w:rPr>").append(rpr).append("</w:rPr>");
        }
        out.append("<w:t xml:space=\"preserve\">").append(esc(buf.toString())).append("</w:t></w:r>");
        buf.setLength(0);
    }

    // ============================================================ paragraphs
    private void p(String style, String pPrExtra, String content) {
        body.append("<w:p><w:pPr>");
        if (style != null) {
            body.append("<w:pStyle w:val=\"").append(style).append("\"/>");
        }
        if (pPrExtra != null) {
            body.append(pPrExtra);
        }
        body.append("</w:pPr>").append(content).append("</w:p>");
    }

    public void titleBlock(String text) {
        p("Title", null, runs(text, null));
    }

    public void subtitle(String text) {
        p("Subtitle", null, runs(text, null));
    }

    public void h1(String text) {
        p("Heading1", null, runs(text, null));
    }

    public void h2(String text) {
        p("Heading2", null, runs(text, null));
    }

    public void para(String text) {
        p(null, null, runs(text, null));
    }

    /** A boxed, shaded paragraph (used for the summary and notes). */
    public void boxed(String text, String fill) {
        p(null, "<w:pBdr><w:top w:val=\"single\" w:sz=\"6\" w:space=\"4\" w:color=\"999999\"/>"
                + "<w:left w:val=\"single\" w:sz=\"6\" w:space=\"4\" w:color=\"999999\"/>"
                + "<w:bottom w:val=\"single\" w:sz=\"6\" w:space=\"4\" w:color=\"999999\"/>"
                + "<w:right w:val=\"single\" w:sz=\"6\" w:space=\"4\" w:color=\"999999\"/></w:pBdr>"
                + "<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"" + fill + "\"/>"
                + "<w:ind w:left=\"120\" w:right=\"120\"/>", runs(text, null));
    }

    public void caption(String text) {
        p("Caption", null, runs(text, null));
    }

    public void bullets(List<String> items) {
        for (String it : items) {
            p("ListParagraph", "<w:numPr><w:ilvl w:val=\"0\"/><w:numId w:val=\"1\"/></w:numPr>",
                    runs(it, null));
        }
    }

    public void numbered(List<String> items) {
        int numId = 2 + numberedLists++;
        for (String it : items) {
            p("ListParagraph", "<w:numPr><w:ilvl w:val=\"0\"/><w:numId w:val=\"" + numId
                    + "\"/></w:numPr>", runs(it, null));
        }
    }

    /** Pseudocode / code block: one paragraph per line, monospace, shaded. */
    public void code(String block) {
        String[] lines = block.split("\n", -1);
        for (int k = 0; k < lines.length; k++) {
            String spacing = k == lines.length - 1 ? "<w:spacing w:before=\"0\" w:after=\"160\"/>" : "";
            String line = lines[k].isEmpty() ? " " : lines[k];
            body.append("<w:p><w:pPr><w:pStyle w:val=\"Code\"/>").append(spacing)
                .append("</w:pPr><w:r><w:t xml:space=\"preserve\">").append(esc(line))
                .append("</w:t></w:r></w:p>");
        }
    }

    public void pageBreak() {
        body.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>");
    }

    // ================================================================ tables
    /**
     * Table in "booktabs" style (rules above/below the header and at the
     * bottom). {@code widths} in twips; {@code align} per column: 'l', 'c', 'r'.
     * {@code groupStarts} (may be null) marks rows that get a thin rule above.
     */
    public void table(String[] header, List<String[]> rows, int[] widths, String align,
                      boolean small, boolean[] groupStarts) {
        int total = 0;
        for (int w : widths) {
            total += w;
        }
        String sz = small ? "<w:sz w:val=\"18\"/>" : "<w:sz w:val=\"20\"/>";
        body.append("<w:tbl><w:tblPr><w:tblW w:w=\"").append(total).append("\" w:type=\"dxa\"/>")
            .append("<w:jc w:val=\"center\"/>")
            .append("<w:tblBorders><w:top w:val=\"single\" w:sz=\"12\" w:space=\"0\" w:color=\"000000\"/>")
            .append("<w:bottom w:val=\"single\" w:sz=\"12\" w:space=\"0\" w:color=\"000000\"/></w:tblBorders>")
            .append("<w:tblLayout w:type=\"fixed\"/>")
            .append("<w:tblCellMar><w:left w:w=\"80\" w:type=\"dxa\"/><w:right w:w=\"80\" w:type=\"dxa\"/>")
            .append("</w:tblCellMar></w:tblPr><w:tblGrid>");
        for (int w : widths) {
            body.append("<w:gridCol w:w=\"").append(w).append("\"/>");
        }
        body.append("</w:tblGrid>");
        row(header, widths, align, sz + "<w:b/>", true, false);
        for (int i = 0; i < rows.size(); i++) {
            row(rows.get(i), widths, align, sz, false, groupStarts != null && groupStarts[i]);
        }
        body.append("</w:tbl>");
    }

    private void row(String[] cells, int[] widths, String align, String rprops, boolean header,
                     boolean ruleAbove) {
        body.append("<w:tr>");
        if (header) {
            body.append("<w:trPr><w:tblHeader/><w:cantSplit/></w:trPr>");
        } else {
            body.append("<w:trPr><w:cantSplit/></w:trPr>");
        }
        for (int c = 0; c < cells.length; c++) {
            body.append("<w:tc><w:tcPr><w:tcW w:w=\"").append(widths[c]).append("\" w:type=\"dxa\"/>");
            if (header) {
                body.append("<w:tcBorders><w:bottom w:val=\"single\" w:sz=\"6\" w:space=\"0\" "
                        + "w:color=\"000000\"/></w:tcBorders>");
            } else if (ruleAbove) {
                body.append("<w:tcBorders><w:top w:val=\"single\" w:sz=\"4\" w:space=\"0\" "
                        + "w:color=\"AAAAAA\"/></w:tcBorders>");
            }
            body.append("<w:vAlign w:val=\"center\"/></w:tcPr>");
            char a = c < align.length() ? align.charAt(c) : 'l';
            String jc = a == 'r' ? "right" : a == 'c' ? "center" : "left";
            body.append("<w:p><w:pPr><w:pStyle w:val=\"TableText\"/><w:keepNext/><w:jc w:val=\"")
                .append(jc).append("\"/></w:pPr>").append(runs(cells[c], rprops)).append("</w:p></w:tc>");
        }
        body.append("</w:tr>");
    }

    // ================================================================ images
    private String drawing(byte[] png, int widthPx, int heightPx, double widthCm) {
        images.add(png);
        int n = images.size();
        long cx = Math.round(widthCm * 360000);
        long cy = Math.round(cx * (double) heightPx / widthPx);
        int id = drawingId++;
        return "<w:r><w:drawing><wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\">"
                + "<wp:extent cx=\"" + cx + "\" cy=\"" + cy + "\"/>"
                + "<wp:docPr id=\"" + id + "\" name=\"Picture " + id + "\"/>"
                + "<wp:cNvGraphicFramePr><a:graphicFrameLocks noChangeAspect=\"1\"/></wp:cNvGraphicFramePr>"
                + "<a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">"
                + "<pic:pic><pic:nvPicPr><pic:cNvPr id=\"" + id + "\" name=\"image" + n + ".png\"/>"
                + "<pic:cNvPicPr/></pic:nvPicPr><pic:blipFill><a:blip r:embed=\"rIdImg" + n + "\"/>"
                + "<a:stretch><a:fillRect/></a:stretch></pic:blipFill><pic:spPr><a:xfrm>"
                + "<a:off x=\"0\" y=\"0\"/><a:ext cx=\"" + cx + "\" cy=\"" + cy + "\"/></a:xfrm>"
                + "<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr></pic:pic>"
                + "</a:graphicData></a:graphic></wp:inline></w:drawing></w:r>";
    }

    /** One centred image. */
    public void image(byte[] png, int widthPx, int heightPx, double widthCm) {
        p("Figure", null, drawing(png, widthPx, heightPx, widthCm));
    }

    /** Several images side by side, each in a borderless table cell. */
    public void imageRow(List<byte[]> pngs, int[] widthPx, int[] heightPx, double widthCm) {
        int cellW = TEXT_WIDTH / pngs.size();
        body.append("<w:tbl><w:tblPr><w:tblW w:w=\"").append(cellW * pngs.size())
            .append("\" w:type=\"dxa\"/><w:jc w:val=\"center\"/><w:tblLayout w:type=\"fixed\"/>")
            .append("</w:tblPr><w:tblGrid>");
        for (int i = 0; i < pngs.size(); i++) {
            body.append("<w:gridCol w:w=\"").append(cellW).append("\"/>");
        }
        body.append("</w:tblGrid><w:tr><w:trPr><w:cantSplit/></w:trPr>");
        for (int i = 0; i < pngs.size(); i++) {
            body.append("<w:tc><w:tcPr><w:tcW w:w=\"").append(cellW).append("\" w:type=\"dxa\"/></w:tcPr>")
                .append("<w:p><w:pPr><w:pStyle w:val=\"Figure\"/></w:pPr>")
                .append(drawing(pngs.get(i), widthPx[i], heightPx[i], widthCm)).append("</w:p></w:tc>");
        }
        body.append("</w:tr></w:tbl>");
    }

    // ================================================================ output
    private static final String NS = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" "
            + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" "
            + "xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\" "
            + "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" "
            + "xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\"";
    private static final String HDR = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n";

    private String documentXml() {
        return HDR + "<w:document " + NS + "><w:body>" + body
                + "<w:sectPr><w:footerReference w:type=\"default\" r:id=\"rIdFooter\"/>"
                + "<w:pgSz w:w=\"11906\" w:h=\"16838\"/>"
                + "<w:pgMar w:top=\"1134\" w:right=\"1134\" w:bottom=\"1134\" w:left=\"1134\" "
                + "w:header=\"567\" w:footer=\"567\" w:gutter=\"0\"/></w:sectPr></w:body></w:document>";
    }

    private static String style(String id, String name, String type, String pPr, String rPr,
                                boolean qFormat) {
        return "<w:style w:type=\"" + type + "\" w:styleId=\"" + id + "\"><w:name w:val=\"" + name
                + "\"/><w:basedOn w:val=\"Normal\"/>" + (qFormat ? "<w:qFormat/>" : "")
                + "<w:pPr>" + pPr + "</w:pPr><w:rPr>" + rPr + "</w:rPr></w:style>";
    }

    private static String stylesXml() {
        String serif = "<w:rFonts w:ascii=\"Times New Roman\" w:hAnsi=\"Times New Roman\" "
                + "w:cs=\"Times New Roman\" w:eastAsia=\"Times New Roman\"/>";
        String mono = "<w:rFonts w:ascii=\"Consolas\" w:hAnsi=\"Consolas\" w:cs=\"Consolas\"/>";
        return HDR + "<w:styles xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">"
                + "<w:docDefaults><w:rPrDefault><w:rPr>" + serif
                + "<w:sz w:val=\"22\"/><w:szCs w:val=\"22\"/><w:lang w:val=\"en-GB\"/></w:rPr></w:rPrDefault>"
                + "<w:pPrDefault><w:pPr><w:spacing w:after=\"120\" w:line=\"264\" w:lineRule=\"auto\"/>"
                + "<w:jc w:val=\"both\"/></w:pPr></w:pPrDefault></w:docDefaults>"
                + "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/>"
                + "<w:qFormat/></w:style>"
                + style("Title", "Title", "paragraph",
                        "<w:jc w:val=\"center\"/><w:spacing w:before=\"0\" w:after=\"120\"/>",
                        serif + "<w:b/><w:sz w:val=\"40\"/>", true)
                + style("Subtitle", "Subtitle", "paragraph",
                        "<w:jc w:val=\"center\"/><w:spacing w:before=\"0\" w:after=\"240\"/>",
                        serif + "<w:sz w:val=\"24\"/>", true)
                + style("Heading1", "heading 1", "paragraph",
                        "<w:keepNext/><w:keepLines/><w:spacing w:before=\"360\" w:after=\"120\"/>"
                        + "<w:pBdr><w:bottom w:val=\"single\" w:sz=\"6\" w:space=\"2\" w:color=\"888888\"/></w:pBdr>"
                        + "<w:jc w:val=\"left\"/><w:outlineLvl w:val=\"0\"/>",
                        serif + "<w:b/><w:sz w:val=\"30\"/>", true)
                + style("Heading2", "heading 2", "paragraph",
                        "<w:keepNext/><w:keepLines/><w:spacing w:before=\"240\" w:after=\"80\"/>"
                        + "<w:jc w:val=\"left\"/><w:outlineLvl w:val=\"1\"/>",
                        serif + "<w:b/><w:sz w:val=\"24\"/>", true)
                + style("Caption", "caption", "paragraph",
                        "<w:jc w:val=\"center\"/><w:spacing w:before=\"60\" w:after=\"240\"/>",
                        serif + "<w:sz w:val=\"19\"/>", true)
                + style("Figure", "Figure", "paragraph",
                        "<w:keepNext/><w:jc w:val=\"center\"/><w:spacing w:before=\"120\" w:after=\"0\"/>",
                        "", false)
                + style("TableText", "Table Text", "paragraph",
                        "<w:spacing w:before=\"20\" w:after=\"20\" w:line=\"240\" w:lineRule=\"auto\"/>",
                        "<w:sz w:val=\"20\"/>", false)
                + style("ListParagraph", "List Paragraph", "paragraph",
                        "<w:spacing w:after=\"60\"/><w:ind w:left=\"720\" w:hanging=\"360\"/>", "", true)
                + style("Code", "Code", "paragraph",
                        "<w:keepLines/><w:keepNext/><w:spacing w:before=\"0\" w:after=\"0\" w:line=\"240\" "
                        + "w:lineRule=\"auto\"/><w:jc w:val=\"left\"/>"
                        + "<w:pBdr><w:left w:val=\"single\" w:sz=\"18\" w:space=\"6\" w:color=\"4A63B5\"/></w:pBdr>"
                        + "<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"F4F6FA\"/>"
                        + "<w:ind w:left=\"200\" w:right=\"100\"/>",
                        mono + "<w:sz w:val=\"16\"/><w:szCs w:val=\"16\"/>", false)
                + style("Footer", "footer", "paragraph", "<w:jc w:val=\"center\"/>",
                        "<w:sz w:val=\"18\"/>", false)
                + "</w:styles>";
    }

    private String numberingXml() {
        StringBuilder sb = new StringBuilder(HDR);
        sb.append("<w:numbering xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">")
          .append("<w:abstractNum w:abstractNumId=\"0\"><w:multiLevelType w:val=\"singleLevel\"/>")
          .append("<w:lvl w:ilvl=\"0\"><w:start w:val=\"1\"/><w:numFmt w:val=\"bullet\"/>")
          .append("<w:lvlText w:val=\"•\"/><w:lvlJc w:val=\"left\"/>")
          .append("<w:pPr><w:ind w:left=\"720\" w:hanging=\"360\"/></w:pPr></w:lvl></w:abstractNum>")
          .append("<w:abstractNum w:abstractNumId=\"1\"><w:multiLevelType w:val=\"singleLevel\"/>")
          .append("<w:lvl w:ilvl=\"0\"><w:start w:val=\"1\"/><w:numFmt w:val=\"decimal\"/>")
          .append("<w:lvlText w:val=\"%1.\"/><w:lvlJc w:val=\"left\"/>")
          .append("<w:pPr><w:ind w:left=\"720\" w:hanging=\"360\"/></w:pPr></w:lvl></w:abstractNum>")
          .append("<w:num w:numId=\"1\"><w:abstractNumId w:val=\"0\"/></w:num>");
        for (int k = 0; k < numberedLists; k++) {
            sb.append("<w:num w:numId=\"").append(2 + k).append("\"><w:abstractNumId w:val=\"1\"/>")
              .append("<w:lvlOverride w:ilvl=\"0\"><w:startOverride w:val=\"1\"/></w:lvlOverride></w:num>");
        }
        return sb.append("</w:numbering>").toString();
    }

    private static String footerXml() {
        return HDR + "<w:ftr xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">"
                + "<w:p><w:pPr><w:pStyle w:val=\"Footer\"/></w:pPr>"
                + "<w:r><w:fldChar w:fldCharType=\"begin\"/></w:r>"
                + "<w:r><w:instrText xml:space=\"preserve\"> PAGE </w:instrText></w:r>"
                + "<w:r><w:fldChar w:fldCharType=\"separate\"/></w:r><w:r><w:t>1</w:t></w:r>"
                + "<w:r><w:fldChar w:fldCharType=\"end\"/></w:r></w:p></w:ftr>";
    }

    private String contentTypes() {
        return HDR + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + "<Default Extension=\"png\" ContentType=\"image/png\"/>"
                + "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>"
                + "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>"
                + "<Override PartName=\"/word/numbering.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.numbering+xml\"/>"
                + "<Override PartName=\"/word/settings.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.settings+xml\"/>"
                + "<Override PartName=\"/word/footer1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.footer+xml\"/>"
                + "<Override PartName=\"/docProps/core.xml\" ContentType=\"application/vnd.openxmlformats-package.core-properties+xml\"/>"
                + "<Override PartName=\"/docProps/app.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.extended-properties+xml\"/>"
                + "</Types>";
    }

    private String documentRels() {
        StringBuilder sb = new StringBuilder(HDR);
        sb.append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
          .append("<Relationship Id=\"rIdStyles\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>")
          .append("<Relationship Id=\"rIdNumbering\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/numbering\" Target=\"numbering.xml\"/>")
          .append("<Relationship Id=\"rIdSettings\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/settings\" Target=\"settings.xml\"/>")
          .append("<Relationship Id=\"rIdFooter\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/footer\" Target=\"footer1.xml\"/>");
        for (int k = 1; k <= images.size(); k++) {
            sb.append("<Relationship Id=\"rIdImg").append(k)
              .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"media/image")
              .append(k).append(".png\"/>");
        }
        return sb.append("</Relationships>").toString();
    }

    /** Write the .docx file. */
    public void save(String path) throws IOException {
        Files.createDirectories(Paths.get(path).toAbsolutePath().getParent());
        try (OutputStream os = Files.newOutputStream(Paths.get(path));
             ZipOutputStream zip = new ZipOutputStream(os)) {
            put(zip, "[Content_Types].xml", contentTypes());
            put(zip, "_rels/.rels", HDR
                    + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                    + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>"
                    + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties\" Target=\"docProps/core.xml\"/>"
                    + "<Relationship Id=\"rId3\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties\" Target=\"docProps/app.xml\"/>"
                    + "</Relationships>");
            put(zip, "word/document.xml", documentXml());
            put(zip, "word/styles.xml", stylesXml());
            put(zip, "word/numbering.xml", numberingXml());
            put(zip, "word/settings.xml", HDR
                    + "<w:settings xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">"
                    + "<w:defaultTabStop w:val=\"720\"/><w:compat><w:compatSetting w:name=\"compatibilityMode\" "
                    + "w:uri=\"http://schemas.microsoft.com/office/word\" w:val=\"15\"/></w:compat></w:settings>");
            put(zip, "word/footer1.xml", footerXml());
            put(zip, "word/_rels/document.xml.rels", documentRels());
            put(zip, "docProps/core.xml", HDR
                    + "<cp:coreProperties xmlns:cp=\"http://schemas.openxmlformats.org/package/2006/metadata/core-properties\" "
                    + "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:dcterms=\"http://purl.org/dc/terms/\" "
                    + "xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\">"
                    + "<dc:title>" + esc(title) + "</dc:title></cp:coreProperties>");
            put(zip, "docProps/app.xml", HDR
                    + "<Properties xmlns=\"http://schemas.openxmlformats.org/officeDocument/2006/extended-properties\">"
                    + "<Application>pcp.report.ReportBuilder</Application></Properties>");
            for (int k = 0; k < images.size(); k++) {
                zip.putNextEntry(new ZipEntry("word/media/image" + (k + 1) + ".png"));
                zip.write(images.get(k));
                zip.closeEntry();
            }
        }
    }

    private static void put(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
