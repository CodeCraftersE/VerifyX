#!/usr/bin/env python3
"""Compile PROJECT_GUIDE.md into a styled PROJECT_GUIDE.pdf using markdown2 + reportlab."""

from __future__ import annotations

import html
import re
import sys
from html.parser import HTMLParser
from pathlib import Path
from typing import List, Optional, Tuple

import markdown2
from reportlab.lib import colors
from reportlab.lib.enums import TA_LEFT
from reportlab.lib.pagesizes import LETTER
from reportlab.lib.styles import ParagraphStyle, getSampleStyleSheet
from reportlab.lib.units import inch
from reportlab.platypus import (
    HRFlowable,
    Paragraph,
    Preformatted,
    SimpleDocTemplate,
    Spacer,
    Table,
    TableStyle,
)

ROOT = Path(__file__).resolve().parent
INPUT_MD = ROOT / "PROJECT_GUIDE.md"
OUTPUT_PDF = ROOT / "PROJECT_GUIDE.pdf"

PRIMARY = colors.HexColor("#1E3A5F")
ACCENT = colors.HexColor("#2E6F9E")
TEXT = colors.HexColor("#1F2933")
MUTED = colors.HexColor("#52606D")
BG_CODE = colors.HexColor("#F4F7FA")
BG_QUOTE = colors.HexColor("#EEF4F8")
BORDER = colors.HexColor("#CBD5E1")
TABLE_HEADER_BG = colors.HexColor("#1E3A5F")
TABLE_ROW_ALT = colors.HexColor("#F8FAFC")


def build_styles():
    base = getSampleStyleSheet()
    return {
        "h1": ParagraphStyle(
            "H1",
            parent=base["Heading1"],
            fontName="Helvetica-Bold",
            fontSize=20,
            leading=25,
            textColor=PRIMARY,
            spaceBefore=6,
            spaceAfter=10,
        ),
        "h2": ParagraphStyle(
            "H2",
            parent=base["Heading2"],
            fontName="Helvetica-Bold",
            fontSize=15,
            leading=20,
            textColor=PRIMARY,
            spaceBefore=16,
            spaceAfter=8,
        ),
        "h3": ParagraphStyle(
            "H3",
            parent=base["Heading3"],
            fontName="Helvetica-Bold",
            fontSize=12,
            leading=16,
            textColor=ACCENT,
            spaceBefore=12,
            spaceAfter=5,
        ),
        "h4": ParagraphStyle(
            "H4",
            parent=base["Heading4"],
            fontName="Helvetica-Bold",
            fontSize=10.5,
            leading=14,
            textColor=TEXT,
            spaceBefore=8,
            spaceAfter=4,
        ),
        "body": ParagraphStyle(
            "Body",
            parent=base["BodyText"],
            fontName="Helvetica",
            fontSize=9.8,
            leading=14.2,
            textColor=TEXT,
            alignment=TA_LEFT,
            spaceAfter=6,
        ),
        "bullet": ParagraphStyle(
            "Bullet",
            parent=base["BodyText"],
            fontName="Helvetica",
            fontSize=9.6,
            leading=13.8,
            textColor=TEXT,
            leftIndent=16,
            firstLineIndent=-9,
            spaceAfter=3.5,
        ),
        "subbullet": ParagraphStyle(
            "SubBullet",
            parent=base["BodyText"],
            fontName="Helvetica",
            fontSize=9.4,
            leading=13.5,
            textColor=TEXT,
            leftIndent=30,
            firstLineIndent=-9,
            spaceAfter=3,
        ),
        "code_block": ParagraphStyle(
            "CodeBlock",
            fontName="Courier",
            fontSize=7.4,
            leading=10.2,
            textColor=colors.HexColor("#102A43"),
        ),
        "quote": ParagraphStyle(
            "Quote",
            fontName="Helvetica-Oblique",
            fontSize=9.5,
            leading=13.8,
            textColor=colors.HexColor("#243B53"),
        ),
        "table_header": ParagraphStyle(
            "TableHeader",
            fontName="Helvetica-Bold",
            fontSize=9,
            leading=12,
            textColor=colors.white,
        ),
        "table_cell": ParagraphStyle(
            "TableCell",
            fontName="Helvetica",
            fontSize=8.8,
            leading=12,
            textColor=TEXT,
        ),
    }


def _normalize_text(text: str) -> str:
    """Replace characters not supported by core Helvetica fonts cleanly."""
    replacements = {
        "\u2192": "->",
        "\u2190": "<-",
        "\u2014": "--",
        "\u2013": "-",
        "\u2018": "'",
        "\u2019": "'",
        "\u201c": '"',
        "\u201d": '"',
        "\u2026": "...",
    }
    for src, dst in replacements.items():
        text = text.replace(src, dst)
    return text


def _convert_inline_html(raw: str) -> str:
    """Convert basic inline HTML tags produced by markdown2 into ReportLab XML."""
    text = raw.replace("\n", " ")
    text = re.sub(r"\s+", " ", text).strip()
    text = re.sub(r"</?strong>", lambda m: "<b>" if m.group(0) == "<strong>" else "</b>", text)
    text = re.sub(r"</?em>", lambda m: "<i>" if m.group(0) == "<em>" else "</i>", text)
    text = re.sub(
        r"<code>(.*?)</code>",
        lambda m: f'<font name="Courier" size="8.8" color="#1E3A5F">{m.group(1)}</font>',
        text,
    )
    text = re.sub(r"</?p>", "", text)
    return _normalize_text(text)


class MarkdownHTMLToFlowables(HTMLParser):
    """Lightweight HTML parser converting markdown2 output to ReportLab flowables."""

    def __init__(self, styles, content_width: float):
        super().__init__(convert_charrefs=False)
        self.styles = styles
        self.content_width = content_width
        self.flowables: List = []

        self._buffer: List[str] = []
        self._in_pre = False
        self._pre_buffer: List[str] = []
        self._in_blockquote = False
        self._quote_parts: List[str] = []
        self._heading_level: Optional[str] = None
        self._in_p = False

        # List tracking: stack of ("ul" | "ol", counter)
        self._list_stack: List[Tuple[str, int]] = []
        self._in_li = False
        self._li_buffer: List[str] = []

        # Table tracking
        self._in_table = False
        self._table_rows: List[List[Tuple[str, bool]]] = []
        self._current_row: List[Tuple[str, bool]] = []
        self._in_cell = False
        self._cell_is_header = False
        self._cell_buffer: List[str] = []

    def _active_buffer(self) -> Optional[List[str]]:
        if self._in_pre:
            return self._pre_buffer
        if self._in_cell:
            return self._cell_buffer
        if self._in_li:
            return self._li_buffer
        if self._heading_level:
            return self._buffer
        if self._in_blockquote and self._in_p:
            return self._quote_parts
        if self._in_p:
            return self._buffer
        return None

    def _flush_li(self):
        if not self._li_buffer:
            return
        content = _convert_inline_html("".join(self._li_buffer))
        self._li_buffer = []
        if not content:
            return
        depth = len(self._list_stack)
        list_type, count = self._list_stack[-1]
        if list_type == "ol":
            marker = f"{count}."
            self._list_stack[-1] = (list_type, count + 1)
        else:
            marker = "&bull;"
        style = self.styles["subbullet"] if depth >= 2 else self.styles["bullet"]
        self.flowables.append(Paragraph(f"<b>{marker}</b> {content}", style))

    def handle_starttag(self, tag: str, attrs):
        if tag in {"h1", "h2", "h3", "h4"}:
            self._heading_level = tag
            self._buffer = []
        elif tag == "hr":
            self.flowables.append(Spacer(1, 6))
            self.flowables.append(HRFlowable(width="100%", thickness=0.8, color=BORDER))
            self.flowables.append(Spacer(1, 6))
        elif tag == "pre":
            self._in_pre = True
            self._pre_buffer = []
        elif tag == "blockquote":
            self._in_blockquote = True
            self._quote_parts = []
        elif tag == "p":
            if not self._in_li:
                self._in_p = True
                if not self._in_blockquote:
                    self._buffer = []
        elif tag in {"ul", "ol"}:
            if self._in_li and self._li_buffer:
                self._flush_li()
            self._list_stack.append((tag, 1))
        elif tag == "li":
            self._in_li = True
            self._li_buffer = []
        elif tag == "table":
            self._in_table = True
            self._table_rows = []
        elif tag == "tr":
            self._current_row = []
        elif tag in {"th", "td"}:
            self._in_cell = True
            self._cell_is_header = tag == "th"
            self._cell_buffer = []
        elif tag in {"strong", "em", "code"}:
            buf = self._active_buffer()
            if buf is not None and not self._in_pre:
                buf.append(f"<{tag}>")
        elif tag == "br":
            buf = self._active_buffer()
            if buf is not None:
                buf.append("<br/>" if not self._in_pre else "\n")

    def handle_endtag(self, tag: str):
        if tag in {"h1", "h2", "h3", "h4"} and self._heading_level == tag:
            text = _convert_inline_html("".join(self._buffer))
            self.flowables.append(Paragraph(text, self.styles[tag]))
            if tag == "h1":
                self.flowables.append(HRFlowable(width="100%", thickness=1.5, color=PRIMARY))
                self.flowables.append(Spacer(1, 8))
            self._heading_level = None
            self._buffer = []
        elif tag == "pre" and self._in_pre:
            code_text = _normalize_text(html.unescape("".join(self._pre_buffer)).rstrip("\n"))
            block = Table(
                [[Preformatted(code_text, self.styles["code_block"])]],
                colWidths=[self.content_width],
            )
            block.setStyle(
                TableStyle(
                    [
                        ("BACKGROUND", (0, 0), (-1, -1), BG_CODE),
                        ("BOX", (0, 0), (-1, -1), 0.6, BORDER),
                        ("LEFTPADDING", (0, 0), (-1, -1), 8),
                        ("RIGHTPADDING", (0, 0), (-1, -1), 8),
                        ("TOPPADDING", (0, 0), (-1, -1), 7),
                        ("BOTTOMPADDING", (0, 0), (-1, -1), 7),
                    ]
                )
            )
            self.flowables.append(Spacer(1, 4))
            self.flowables.append(block)
            self.flowables.append(Spacer(1, 8))
            self._in_pre = False
            self._pre_buffer = []
        elif tag == "blockquote" and self._in_blockquote:
            quote_text = _convert_inline_html("".join(self._quote_parts))
            if quote_text:
                box = Table(
                    [[Paragraph(quote_text, self.styles["quote"])]],
                    colWidths=[self.content_width],
                )
                box.setStyle(
                    TableStyle(
                        [
                            ("BACKGROUND", (0, 0), (-1, -1), BG_QUOTE),
                            ("LINEBEFORE", (0, 0), (0, -1), 3, ACCENT),
                            ("LEFTPADDING", (0, 0), (-1, -1), 10),
                            ("RIGHTPADDING", (0, 0), (-1, -1), 10),
                            ("TOPPADDING", (0, 0), (-1, -1), 7),
                            ("BOTTOMPADDING", (0, 0), (-1, -1), 7),
                        ]
                    )
                )
                self.flowables.append(Spacer(1, 4))
                self.flowables.append(box)
                self.flowables.append(Spacer(1, 8))
            self._in_blockquote = False
            self._quote_parts = []
        elif tag == "p":
            if self._in_blockquote and self._in_p:
                self._quote_parts.append(" ")
            elif self._in_p and not self._in_li:
                text = _convert_inline_html("".join(self._buffer))
                if text:
                    self.flowables.append(Paragraph(text, self.styles["body"]))
                self._buffer = []
            self._in_p = False
        elif tag == "li":
            self._flush_li()
            self._in_li = False
        elif tag in {"ul", "ol"}:
            if self._list_stack:
                self._list_stack.pop()
            if not self._list_stack:
                self.flowables.append(Spacer(1, 4))
        elif tag in {"th", "td"}:
            cell_html = _convert_inline_html("".join(self._cell_buffer))
            self._current_row.append((cell_html, self._cell_is_header))
            self._in_cell = False
            self._cell_buffer = []
        elif tag == "tr":
            if self._current_row:
                self._table_rows.append(self._current_row)
            self._current_row = []
        elif tag == "table" and self._in_table:
            self._render_table()
            self._in_table = False
            self._table_rows = []
        elif tag in {"strong", "em", "code"}:
            buf = self._active_buffer()
            if buf is not None and not self._in_pre:
                buf.append(f"</{tag}>")

    def handle_data(self, data: str):
        buf = self._active_buffer()
        if buf is not None:
            buf.append(data)

    def handle_entityref(self, name: str):
        buf = self._active_buffer()
        if buf is not None:
            buf.append(f"&{name};")

    def handle_charref(self, name: str):
        buf = self._active_buffer()
        if buf is not None:
            buf.append(f"&#{name};")

    def _render_table(self):
        if not self._table_rows:
            return
        num_cols = max(len(r) for r in self._table_rows)
        if num_cols == 4:
            col_widths = [
                self.content_width * 0.17,
                self.content_width * 0.14,
                self.content_width * 0.25,
                self.content_width * 0.44,
            ]
        else:
            col_widths = [self.content_width / num_cols] * num_cols

        data = []
        for row in self._table_rows:
            padded = row + [("", False)] * (num_cols - len(row))
            data.append(
                [
                    Paragraph(
                        cell_text,
                        self.styles["table_header"] if is_header else self.styles["table_cell"],
                    )
                    for cell_text, is_header in padded
                ]
            )

        table = Table(data, colWidths=col_widths, repeatRows=1)
        style_cmds = [
            ("BACKGROUND", (0, 0), (-1, 0), TABLE_HEADER_BG),
            ("GRID", (0, 0), (-1, -1), 0.5, BORDER),
            ("VALIGN", (0, 0), (-1, -1), "TOP"),
            ("LEFTPADDING", (0, 0), (-1, -1), 7),
            ("RIGHTPADDING", (0, 0), (-1, -1), 7),
            ("TOPPADDING", (0, 0), (-1, -1), 6),
            ("BOTTOMPADDING", (0, 0), (-1, -1), 6),
        ]
        for row_idx in range(1, len(data)):
            if row_idx % 2 == 0:
                style_cmds.append(("BACKGROUND", (0, row_idx), (-1, row_idx), TABLE_ROW_ALT))
        table.setStyle(TableStyle(style_cmds))

        self.flowables.append(Spacer(1, 5))
        self.flowables.append(table)
        self.flowables.append(Spacer(1, 8))


def draw_header_footer(canvas, doc):
    canvas.saveState()
    width, height = LETTER
    canvas.setFont("Helvetica", 8)
    canvas.setFillColor(MUTED)
    canvas.drawString(0.75 * inch, height - 0.45 * inch, "AI Attendance System  |  Project Guide")
    canvas.drawRightString(width - 0.75 * inch, 0.42 * inch, f"Page {doc.page}")
    canvas.setStrokeColor(BORDER)
    canvas.setLineWidth(0.5)
    canvas.line(0.75 * inch, 0.55 * inch, width - 0.75 * inch, 0.55 * inch)
    canvas.restoreState()


def build_pdf(md_path: Path = INPUT_MD, pdf_path: Path = OUTPUT_PDF) -> Path:
    if not md_path.exists():
        print(f"Error: {md_path} not found.", file=sys.stderr)
        sys.exit(1)

    md_text = md_path.read_text(encoding="utf-8")
    html_text = markdown2.markdown(
        md_text,
        extras=["fenced-code-blocks", "tables", "strike", "cuddled-lists"],
    )

    doc = SimpleDocTemplate(
        str(pdf_path),
        pagesize=LETTER,
        leftMargin=0.75 * inch,
        rightMargin=0.75 * inch,
        topMargin=0.72 * inch,
        bottomMargin=0.72 * inch,
        title="AI Attendance System - Project Guide",
    )

    styles = build_styles()
    parser = MarkdownHTMLToFlowables(styles, content_width=doc.width)
    parser.feed(html_text)
    parser.close()

    doc.build(
        parser.flowables,
        onFirstPage=draw_header_footer,
        onLaterPages=draw_header_footer,
    )
    return pdf_path


if __name__ == "__main__":
    output = build_pdf()
    print(f"Generated {output} ({output.stat().st_size:,} bytes)")
