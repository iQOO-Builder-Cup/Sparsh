"""
Builds Sparsh_AI_Pitch_Deck_Landscape.pptx (12 slides, 16:9 widescreen, fully editable native PowerPoint)
matching the crisp Sparsh AI visual system, human copy, and real product UI screenshots.
"""
from __future__ import annotations

import pathlib
from PIL import Image
from pptx import Presentation
from pptx.dml.color import RGBColor
from pptx.enum.shapes import MSO_SHAPE
from pptx.enum.text import PP_ALIGN, MSO_ANCHOR
from pptx.util import Inches, Pt

ROOT = pathlib.Path(__file__).resolve().parent
ASSETS = ROOT / "assets"
OUT_PPTX = ROOT.parent / "Sparsh_AI_Pitch_Deck_Landscape.pptx"

WHITE = RGBColor(0xFF, 0xFF, 0xFF)
PANEL = RGBColor(0xF7, 0xF8, 0xFA)
BORDER = RGBColor(0xDC, 0xE1, 0xE7)
BORDER_LIGHT = RGBColor(0xE5, 0xE7, 0xEB)
INK = RGBColor(0x11, 0x18, 0x27)
INK2 = RGBColor(0x37, 0x41, 0x51)
INK3 = RGBColor(0x6B, 0x72, 0x80)
TEAL = RGBColor(0x1F, 0x29, 0x37)
TEAL_SOFT = RGBColor(0xF3, 0xF4, 0xF6)
TEAL_DOT = RGBColor(0x9C, 0xA3, 0xAF)
EMERALD = RGBColor(0x11, 0x18, 0x27)
EMERALD_SOFT = RGBColor(0xF3, 0xF4, 0xF6)
COBALT = RGBColor(0x37, 0x41, 0x51)
COBALT_SOFT = RGBColor(0xF3, 0xF4, 0xF6)
INDIGO = RGBColor(0x37, 0x41, 0x51)
INDIGO_SOFT = RGBColor(0xF3, 0xF4, 0xF6)
AMBER = RGBColor(0x4B, 0x55, 0x63)
AMBER_SOFT = RGBColor(0xF8, 0xF9, 0xFA)
AMBER_TEXT = RGBColor(0x37, 0x41, 0x51)
CORAL = RGBColor(0x37, 0x41, 0x51)
CORAL_SOFT = RGBColor(0xF3, 0xF4, 0xF6)
DARK = RGBColor(0x11, 0x18, 0x27)
DARK_BORDER = RGBColor(0x37, 0x41, 0x51)
DARK_MUTED = RGBColor(0xD1, 0xD5, 0xDB)
MINT = RGBColor(0xE5, 0xE7, 0xEB)

FONT = "Helvetica Neue"
TOTAL_SLIDES = 12


def new_deck() -> Presentation:
    prs = Presentation()
    prs.slide_width = Inches(13.333)
    prs.slide_height = Inches(7.5)
    return prs


def add_rect(slide, x, y, w, h, fill=WHITE, border=BORDER, border_pt=0.9, rounded=True):
    s = slide.shapes.add_shape(MSO_SHAPE.ROUNDED_RECTANGLE if rounded else MSO_SHAPE.RECTANGLE,
                               Inches(x), Inches(y), Inches(w), Inches(h))
    if rounded:
        s.adjustments[0] = 0.045
    s.fill.solid()
    s.fill.fore_color.rgb = fill
    if border is not None:
        s.line.color.rgb = border
        s.line.width = Pt(border_pt)
    else:
        s.line.fill.background()
    s.shadow.inherit = False
    return s


def add_text(slide, x, y, w, h, text, size=12, color=INK, bold=False, italic=False,
             align=PP_ALIGN.LEFT, valign=MSO_ANCHOR.TOP, line_spacing=1.18):
    tb = slide.shapes.add_textbox(Inches(x), Inches(y), Inches(w), Inches(h))
    tf = tb.text_frame
    tf.word_wrap = True
    tf.margin_left = tf.margin_right = tf.margin_top = tf.margin_bottom = Inches(0)
    tf.vertical_anchor = valign
    p = tf.paragraphs[0]
    p.alignment = align
    p.line_spacing = line_spacing
    r = p.add_run()
    r.text = text
    r.font.name = FONT
    r.font.size = Pt(size)
    r.font.bold = bold
    r.font.italic = italic
    r.font.color.rgb = color
    return tb


def add_mixed_heading(slide, x, y, w, h, lead_text: str, accent_text: str, size=29, accent_size=32, lead_color=INK):
    tb = slide.shapes.add_textbox(Inches(x), Inches(y), Inches(w), Inches(h))
    tf = tb.text_frame
    tf.word_wrap = True
    tf.margin_left = tf.margin_right = tf.margin_top = tf.margin_bottom = Inches(0)
    p = tf.paragraphs[0]
    r1 = p.add_run()
    r1.text = lead_text
    r1.font.name = FONT
    r1.font.size = Pt(size)
    r1.font.bold = True
    r1.font.color.rgb = lead_color
    if accent_text:
        r2 = p.add_run()
        r2.text = accent_text
        r2.font.name = "Georgia"
        r2.font.size = Pt(accent_size)
        r2.font.italic = False
        r2.font.color.rgb = TEAL
    return tb


def add_pill(slide, x, y, w, text, fg=TEAL, bg=TEAL_SOFT, border=None, size=7.8):
    s = slide.shapes.add_shape(MSO_SHAPE.ROUNDED_RECTANGLE, Inches(x), Inches(y), Inches(w), Inches(0.28))
    s.adjustments[0] = 0.5
    s.fill.solid()
    s.fill.fore_color.rgb = bg
    if border is not None:
        s.line.color.rgb = border
        s.line.width = Pt(0.75)
    else:
        s.line.fill.background()
    s.shadow.inherit = False
    tf = s.text_frame
    tf.margin_left = tf.margin_right = Inches(0.06)
    tf.margin_top = tf.margin_bottom = Inches(0)
    tf.vertical_anchor = MSO_ANCHOR.MIDDLE
    p = tf.paragraphs[0]
    p.alignment = PP_ALIGN.CENTER
    r = p.add_run()
    r.text = text.upper()
    r.font.name = FONT
    r.font.size = Pt(size)
    r.font.bold = True
    r.font.color.rgb = fg
    return s


def add_picture_cover(slide, img_path: pathlib.Path, x, y, w, h):
    with Image.open(img_path) as im:
        iw, ih = im.size
    tr = w / h
    ir = iw / ih
    pic = slide.shapes.add_picture(str(img_path), Inches(x), Inches(y), Inches(w), Inches(h))
    if ir > tr:
        c = (ir - tr) / (2 * ir)
        pic.crop_left = pic.crop_right = c
    elif ir < tr:
        c = (tr - ir) / (2 * tr)
        pic.crop_top = pic.crop_bottom = c
    return pic


def add_phone(slide, img_path: pathlib.Path, x, y, w, h, caption=None, sub=None):
    add_rect(slide, x, y, w, h, fill=INK, border=RGBColor(0x33, 0x41, 0x55), border_pt=1.4, rounded=True)
    pad = 0.065
    add_picture_cover(slide, img_path, x + pad, y + pad, w - 2 * pad, h - 2 * pad)
    if caption:
        add_text(slide, x - 0.16, y + h + 0.09, w + 0.32, 0.24, caption, size=10.5, bold=True, align=PP_ALIGN.CENTER)
    if sub:
        add_text(slide, x - 0.22, y + h + 0.31, w + 0.44, 0.22, sub, size=8.8, color=INK2, align=PP_ALIGN.CENTER)


def add_chrome(slide, idx: int, sub: str, foot: str):
    ln_top = slide.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(0.48), Inches(0.66), Inches(12.37), Inches(0.012))
    ln_top.fill.solid(); ln_top.fill.fore_color.rgb = BORDER_LIGHT; ln_top.line.fill.background()

    o1 = slide.shapes.add_shape(MSO_SHAPE.OVAL, Inches(0.48), Inches(0.27), Inches(0.27), Inches(0.27))
    o1.fill.background(); o1.line.color.rgb = TEAL; o1.line.width = Pt(1.8)
    o2 = slide.shapes.add_shape(MSO_SHAPE.OVAL, Inches(0.555), Inches(0.345), Inches(0.12), Inches(0.12))
    o2.fill.solid(); o2.fill.fore_color.rgb = INK; o2.line.fill.background()

    tb = slide.shapes.add_textbox(Inches(0.84), Inches(0.28), Inches(1.45), Inches(0.26))
    tf = tb.text_frame
    tf.margin_left = tf.margin_right = tf.margin_top = tf.margin_bottom = Inches(0)
    p = tf.paragraphs[0]
    r1 = p.add_run(); r1.text = "SPARSH "; r1.font.name = FONT; r1.font.size = Pt(10.8); r1.font.bold = True; r1.font.color.rgb = INK
    r2 = p.add_run(); r2.text = "AI"; r2.font.name = FONT; r2.font.size = Pt(10.8); r2.font.bold = True; r2.font.color.rgb = TEAL
    add_text(slide, 1.90, 0.29, 6.2, 0.24, f"·   {sub}", size=9.8, color=INK3)

    dx = 10.76
    for i in range(1, TOTAL_SLIDES + 1):
        dw = 0.24 if i == idx else 0.075
        fill = TEAL if i == idx else (TEAL_DOT if i < idx else BORDER)
        d = slide.shapes.add_shape(MSO_SHAPE.ROUNDED_RECTANGLE, Inches(dx), Inches(0.37), Inches(dw), Inches(0.075))
        d.adjustments[0] = 0.5
        d.fill.solid(); d.fill.fore_color.rgb = fill; d.line.fill.background()
        dx += dw + 0.045
    add_text(slide, 12.18, 0.28, 0.68, 0.24, f"{idx:02d} / {TOTAL_SLIDES}", size=9.5, bold=True, color=INK2, align=PP_ALIGN.RIGHT)

    ln_bot = slide.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(0.48), Inches(7.00), Inches(12.37), Inches(0.012))
    ln_bot.fill.solid(); ln_bot.fill.fore_color.rgb = BORDER_LIGHT; ln_bot.line.fill.background()
    add_text(slide, 0.48, 7.08, 10.6, 0.26, foot, size=8.8, color=INK3)
    add_text(slide, 12.18, 7.08, 0.68, 0.26, f"{idx:02d} / {TOTAL_SLIDES}", size=8.8, bold=True, color=INK2, align=PP_ALIGN.RIGHT)


def add_eyebrow_title(slide, eyebrow: str, lead: str, accent: str, sub: str | None = None, size=27.5, asize=30.5):
    bar = slide.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(0.48), Inches(0.90), Inches(0.16), Inches(0.032))
    bar.fill.solid(); bar.fill.fore_color.rgb = TEAL; bar.line.fill.background()
    add_text(slide, 0.72, 0.80, 9.5, 0.22, eyebrow.upper(), size=8.6, bold=True, color=TEAL)
    add_mixed_heading(slide, 0.48, 1.03, 11.4, 0.52, lead, accent, size=size, accent_size=asize)
    if sub:
        add_text(slide, 0.48, 1.56, 9.8, 0.40, sub, size=11.0, color=INK2)


def add_kpis(slide, y, items):
    add_rect(slide, 0.48, y, 12.37, 0.86, fill=WHITE, border=BORDER, rounded=True)
    cw = 12.37 / len(items)
    for i, (dc, val, lbl) in enumerate(items):
        cx = 0.48 + i * cw
        if i > 0:
            sep = slide.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(cx), Inches(y + 0.16), Inches(0.012), Inches(0.54))
            sep.fill.solid(); sep.fill.fore_color.rgb = BORDER_LIGHT; sep.line.fill.background()
        add_text(slide, cx + 0.24, y + 0.12, cw - 0.36, 0.36, val, size=20.0, bold=True, color=INK)
        add_text(slide, cx + 0.24, y + 0.50, cw - 0.36, 0.26, lbl, size=9.2, color=INK3)


def add_card(slide, x, y, w, h, kicker=None, title=None, body=None, fill=WHITE, border=BORDER,
             kicker_color=TEAL, title_color=INK, body_color=INK2, title_size=12.2, body_size=9.8, pill=None):
    add_rect(slide, x, y, w, h, fill=fill, border=border, rounded=True)
    cy = y + 0.15
    if kicker:
        add_text(slide, x + 0.18, cy, w - 0.36, 0.18, kicker.upper(), size=7.8, bold=True, color=kicker_color)
        cy += 0.22
    if title:
        tw = w - (1.26 if pill else 0.36)
        add_text(slide, x + 0.18, cy, tw, 0.30, title, size=title_size, bold=True, color=title_color)
        if pill:
            pt, pfg, pbg, pbd = pill
            add_pill(slide, x + w - 1.12, cy - 0.02, 0.94, pt, fg=pfg, bg=pbg, border=pbd, size=7.2)
        cy += 0.29
    if body:
        add_text(slide, x + 0.18, cy, w - 0.36, h - (cy - y) - 0.12, body, size=body_size, color=body_color, line_spacing=1.26)


def add_banner(slide, y, text, amber=False):
    fill = PANEL
    bd = BORDER
    bar_c = RGBColor(0x6B, 0x72, 0x80) if amber else INK
    txt_c = INK2
    add_rect(slide, 0.48, y, 12.37, 0.43, fill=fill, border=bd, rounded=True)
    bar = slide.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(0.48), Inches(y + 0.07), Inches(0.045), Inches(0.29))
    bar.fill.solid(); bar.fill.fore_color.rgb = bar_c; bar.line.fill.background()
    add_text(slide, 0.66, y + 0.06, 12.02, 0.31, text, size=9.2, color=txt_c, valign=MSO_ANCHOR.MIDDLE)


def build():
    prs = new_deck()
    blank = prs.slide_layouts[6]

    # 1. COVER
    s = prs.slides.add_slide(blank)
    add_chrome(s, 1, "HealthTech Track · iQOO Builders Cup – India Edition",
               "Sparsh AI · Preventive screening & trend tool — blood tests diagnose diabetes.")
    add_eyebrow_title(s, "The Pocket Biothesiometer", "Sparsh AI — ", "Nerve, Balance & Foot Care.",
                      "A 90-second, 100% offline diabetic foot screening tool — turning the smartphone already in your pocket into an early warning system at zero extra hardware cost.",
                      size=33, asize=36)
    add_pill(s, 10.65, 1.56, 2.20, "● 0 Bytes Cloud Egress", fg=MINT, bg=DARK, border=DARK_BORDER, size=7.6)

    add_rect(s, 0.48, 2.08, 12.37, 3.74, fill=PANEL, border=BORDER, rounded=True)
    add_picture_cover(s, ASSETS / "india_screening.jpg", 0.70, 2.30, 5.56, 3.30)
    add_phone(s, ASSETS / "ui_home.png", 6.52, 2.24, 1.72, 3.42)
    add_card(s, 8.50, 2.32, 4.12, 1.72, kicker="Why It Matters",
             title="Silent nerve loss stays hidden.",
             body="Busy families skip clinic queues until a tiny blister becomes an emergency. Sparsh AI moves preventive checks home in 90 seconds.",
             title_size=13.5, body_size=9.8)
    add_pill(s, 8.68, 3.60, 1.32, "No Clinic Queues", fg=EMERALD, bg=EMERALD_SOFT, border=RGBColor(0xD1, 0xD5, 0xDB), size=7.2)
    add_pill(s, 10.10, 3.60, 1.24, "Hindi & English", fg=COBALT, bg=COBALT_SOFT, border=RGBColor(0xD1, 0xD5, 0xDB), size=7.2)
    # Stanford University card with real emblem + Cardinal top accent
    add_rect(s, 8.50, 4.18, 4.12, 1.40, fill=WHITE, border=BORDER, rounded=True)
    st_bar = s.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(8.56), Inches(4.18), Inches(4.00), Inches(0.055))
    st_bar.fill.solid(); st_bar.fill.fore_color.rgb = INK; st_bar.line.fill.background()
    s.shapes.add_picture(str(ASSETS / "stanford_emblem.png"), Inches(8.66), Inches(4.42), width=Inches(0.68))
    st_sep = s.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(9.46), Inches(4.42), Inches(0.012), Inches(0.96))
    st_sep.fill.solid(); st_sep.fill.fore_color.rgb = BORDER; st_sep.line.fill.background()
    add_text(s, 9.60, 4.38, 1.75, 0.20, "PEER-REVIEWED · JDST", size=7.4, bold=True, color=INK)
    add_text(s, 11.35, 4.38, 1.12, 0.20, "Adenekan et al.", size=7.4, color=INK3, align=PP_ALIGN.RIGHT)
    add_text(s, 9.60, 4.62, 2.86, 0.84,
             "Stanford University showed phone vibration tests correlate with tuning-fork exams — 80 Hz hit AUC 0.86 (vs. 0.67 at 230 Hz, N = 68).",
             size=8.7, color=INK2, line_spacing=1.22)
    add_kpis(s, 5.98, [
        (TEAL, "90 sec", "Complete offline screening"),
        (COBALT, "₹0", "Extra hardware needed"),
        (INDIGO, "80–120 Hz", "Clinical low-frequency target"),
        (EMERALD, "0 bytes", "Sent to any cloud server"),
    ])

    # 2. INDIA CRISIS (left full-text editorial box + right single snapshot box)
    s = prs.slides.add_slide(blank)
    add_chrome(s, 2, "The Crisis & Access Gap in India",
               "Sparsh AI · Early neuropathy, balance & plantar risk screening prototype.")
    add_eyebrow_title(s, "India’s Silent Epidemic", "101M Diabetics. ", "~100,000 Preventable Amputations a Year.", size=27.5, asize=30.5)

    # Left box: full editorial brief prose
    add_rect(s, 0.48, 1.72, 8.20, 4.54, fill=WHITE, border=BORDER, rounded=True)
    add_text(s, 0.78, 1.94, 7.60, 0.22, "EDITORIAL BRIEF · WHY EARLY FOOT SCREENING MATTERS", size=8.0, bold=True, color=INK3)
    ldiv = s.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(0.78), Inches(2.22), Inches(7.60), Inches(0.012))
    ldiv.fill.solid(); ldiv.fill.fore_color.rgb = BORDER_LIGHT; ldiv.line.fill.background()

    paragraphs = [
        ("India is home to ", "101 million adults living with diabetes", INK,
         " and another ", "136 million with prediabetes", INK,
         ", according to the ICMR-INDIAB study. More than half are never screened for early nerve damage, leaving ",
         "15–25%", INK,
         " at lifetime risk of a diabetic foot ulcer — the root cause behind roughly ",
         "80%", INK, " of non-traumatic lower-limb amputations."),
        ("Standard clinical biothesiometers cost ", "₹15,000–₹80,000", INK,
         " and remain concentrated inside urban hospital OPDs. Most families never encounter one until quiet numbness turns into an unnoticed injury, infection, or emergency — even though roughly ",
         "85% of India’s ~100,000 annual amputations are preventable", INK,
         " with routine early checks."),
        ("Sparsh AI turns the smartphone already in a family’s pocket into a 90-second, offline first-line check at ",
         "₹0 extra hardware cost", INK,
         ". It pairs a built-in ", "MDRF IDRS", INK,
         " diabetes risk check with adaptive vibration testing, a standing Romberg balance test, and a flash-pair sole scan — flagging high-risk adults early for confirmatory HbA1c blood testing and clinical review."),
        ("That opens an addressable need spanning ", "237M+ Indian adults", INK,
         ", roughly ", "150,000 primary health centers", INK,
         ", OPDs, and ASHA workers — starting with Tier-1 and Tier-2 diabetes clinics, families, and community foot camps."),
    ]
    tb = s.shapes.add_textbox(Inches(0.78), Inches(2.40), Inches(7.60), Inches(3.62))
    tf = tb.text_frame
    tf.word_wrap = True
    tf.margin_left = tf.margin_right = tf.margin_top = tf.margin_bottom = 0
    for idx, segs in enumerate(paragraphs):
        p = tf.paragraphs[0] if idx == 0 else tf.add_paragraph()
        p.line_spacing = 1.40
        p.space_after = Pt(12) if idx < len(paragraphs) - 1 else Pt(0)
        j = 0
        while j < len(segs):
            txt = segs[j]
            if j + 1 < len(segs) and isinstance(segs[j + 1], RGBColor):
                r = p.add_run(); r.text = txt
                r.font.name = FONT; r.font.size = Pt(11.4); r.font.bold = True; r.font.color.rgb = segs[j + 1]
                j += 2
            else:
                r = p.add_run(); r.text = txt
                r.font.name = FONT; r.font.size = Pt(11.4); r.font.bold = False; r.font.color.rgb = INK2
                j += 1

    # Right box: ONE single summary snapshot box
    add_rect(s, 8.92, 1.72, 3.93, 4.54, fill=PANEL, border=BORDER, rounded=True)
    add_text(s, 9.20, 1.94, 3.38, 0.22, "INDIA SNAPSHOT · AT A GLANCE", size=8.0, bold=True, color=INK3)
    rdiv = s.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(9.20), Inches(2.22), Inches(3.37), Inches(0.012))
    rdiv.fill.solid(); rdiv.fill.fore_color.rgb = BORDER; rdiv.line.fill.background()

    stats = [
        ("Adults with diabetes", "101M", False),
        ("Adults with prediabetes", "136M", False),
        ("Never screened for nerve loss", ">50%", False),
        ("Annual amputations", "~100K", False),
        ("Lifetime foot ulcer risk", "15–25%", False),
        ("Preventable early", "~85%", False),
        ("Clinic biothesiometer", "₹15K–₹80K", False),
        ("Sparsh AI extra hardware", "₹0", True),
    ]
    sy = 2.34
    rh = 0.47
    for idx, (lbl, val, emph) in enumerate(stats):
        add_text(s, 9.20, sy + 0.08, 2.25, 0.28, lbl, size=9.8, bold=emph, color=INK if emph else INK2, valign=MSO_ANCHOR.MIDDLE)
        add_text(s, 11.20, sy + 0.06, 1.37, 0.30, val, size=13.2 if idx < 6 else 12.6, bold=True, color=INK, align=PP_ALIGN.RIGHT, valign=MSO_ANCHOR.MIDDLE)
        if idx < len(stats) - 1:
            hr = s.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(9.20), Inches(sy + rh - 0.02), Inches(3.37), Inches(0.008))
            hr.fill.solid(); hr.fill.fore_color.rgb = BORDER_LIGHT; hr.line.fill.background()
        sy += rh

    rule = s.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(0.48), Inches(6.42), Inches(12.37), Inches(0.012))
    rule.fill.solid(); rule.fill.fore_color.rgb = BORDER_LIGHT; rule.line.fill.background()
    add_text(s, 0.48, 6.50, 12.37, 0.30,
             "Sources: ICMR-INDIAB Study (The Lancet Diabetes & Endocrinology, 2023) · International Working Group on the Diabetic Foot (IWGDF) · Madras Diabetes Research Foundation (IDRS).",
             size=8.4, color=INK3, valign=MSO_ANCHOR.MIDDLE)

    # 3. REAL PRODUCT UI
    s = prs.slides.add_slide(blank)
    add_chrome(s, 3, "Product Experience · Actual Shipped Android UI",
               "Sparsh AI · Actual Android screenshots captured from our working Kotlin + Compose app.")
    add_eyebrow_title(s, "Real Product Screens", "Calm, Consumer-Grade UX. ", "Clinical Rigor Inside.")
    add_pill(s, 9.85, 1.08, 3.00, "Live App · Sample Case: Ramesh", fg=COBALT, bg=COBALT_SOFT, border=RGBColor(0xD1, 0xD5, 0xDB))
    add_rect(s, 0.48, 1.66, 12.37, 4.62, fill=PANEL, border=BORDER, rounded=True)
    for i, (fn, cap, sub) in enumerate([
        ("ui_intake.png", "01 · Quick Risk Check", "Diabetes score & symptom flags"),
        ("ui_guide.png", "02 · Guided Posture", "Visual toe touch + feature guide"),
        ("ui_results.png", "03 · 3-Ring Clarity", "Sensitivity · Balance · Honesty"),
        ("ui_trends.png", "04 · 6-Month Drift", "Catches gradual shifts early"),
    ]):
        add_phone(s, ASSETS / fn, 0.94 + i * 3.04, 1.88, 1.90, 3.80, caption=cap, sub=sub)
    add_banner(s, 6.42, "Designed for everyone: Large 56 dp buttons, physical Volume-key answers, voice cues (Haan / Nahi), English & Hindi UI, and offline read-aloud.")

    # 4. FLAGSHIP SILICON
    s = prs.slides.add_slide(blank)
    add_chrome(s, 4, "Flagship Silicon · Built for iQOO 16",
               "Sparsh AI · Optimized for iQOO 16 (Snapdragon 8 Elite Gen 6 · Dual-Axis 091640 Motor · Adreno GPU · Hexagon NPU).")
    add_eyebrow_title(s, "Hardware Meets HealthTech", "Turning Gaming Silicon Into a ", "Clinical Instrument.")
    add_rect(s, 0.48, 1.66, 12.37, 4.62, fill=PANEL, border=BORDER, rounded=True)
    add_picture_cover(s, ASSETS / "iqoo16_dual_axis.jpg", 0.68, 1.88, 6.72, 3.60)
    add_pill(s, 0.84, 2.02, 1.92, "● X-Axis Lateral Waves", fg=COBALT, bg=WHITE, border=RGBColor(0xD1, 0xD5, 0xDB), size=7.2)
    add_pill(s, 2.86, 2.02, 1.82, "● Z-Axis Depth Waves", fg=EMERALD, bg=WHITE, border=RGBColor(0xD1, 0xD5, 0xDB), size=7.2)
    add_pill(s, 0.84, 5.06, 2.48, "091640 X+Z Dual-Axis · 576 mm³", fg=MINT, bg=DARK, border=DARK_BORDER, size=7.1)
    add_card(s, 0.68, 5.56, 3.28, 0.52, kicker="Standard Phone  ·  1D Side-to-Side Buzz",
             fill=WHITE, border=BORDER, kicker_color=INK3)
    add_card(s, 4.10, 5.56, 3.30, 0.52, kicker="iQOO 16 Dual-Axis  ·  2D Precision Impulse",
             fill=TEAL_SOFT, border=RGBColor(0xD1, 0xD5, 0xDB), kicker_color=TEAL)

    add_card(s, 7.60, 1.88, 5.04, 0.96, title="Why Dual-Axis Wins for Nerve Tests",
             body="Combines horizontal (X) + vertical (Z) motion in one cavity — sharper start/stop pulses straight into the toe pad.", body_size=9.2)
    add_card(s, 7.60, 2.95, 5.04, 0.96, title="Adreno GPU + Hexagon NPU Ready",
             body="Zero-copy GLES 3.2 sole perfusion maps plus fast local AI inference — flagship power beyond gaming.", body_size=9.2)
    add_card(s, 7.60, 4.02, 5.04, 0.96, title="400–500 Hz IMU + 50 MP OIS",
             body="Closes the loop on every vibration pulse, measures balance sway, and keeps sole photos crisp without a tripod.", body_size=9.2)
    add_card(s, 7.60, 5.09, 5.04, 0.96, title="Adapts Across 4 Real Android Phones",
             body="OnePlus, realme, vivo & Nothing — our 5-path probe measures real motor limits live on launch, never guessing.",
             fill=DARK, border=DARK_BORDER, title_color=WHITE, body_color=DARK_MUTED, body_size=9.2)
    add_banner(s, 6.42, "Target Platform: Android 10–16 phones (arm64-v8a). Hardware capabilities are measured live on launch — never assumed from spec sheets.")

    # 5. CALIBRATION
    s = prs.slides.add_slide(blank)
    add_chrome(s, 5, "Physics Calibration & Skin-Contact Protection",
               "Sparsh AI · Raw physical units (g RMS, μm, dB) always appear alongside provisional V-eqv* indices.")
    add_eyebrow_title(s, "Measure, Never Guess", "2-Second Self-Calibration & ", "Live Touch Guard.")
    add_kpis(s, 1.64, [
        (TEAL, "100–120 Hz", "Hospital biothesiometer band"),
        (COBALT, "128 Hz", "Clinical tuning fork"),
        (INDIGO, "130–230 Hz", "Phone vibration motors"),
        (EMERALD, "60–400 Hz", "Human touch-nerve window"),
    ])
    add_rect(s, 0.48, 2.66, 12.37, 2.94, fill=PANEL, border=BORDER, rounded=True)
    add_card(s, 0.68, 2.86, 5.88, 2.54, kicker="1 · Self-Calibration Curve  (2 Seconds · Cached 24h)",
             title="Measures True Vibration Force",
             body="•  Raw phone sliders vary wildly between brands and weak drives.\n•  A quick 2-second sweep maps deadzones and real force.\n•  Every nerve test uses measured strength, not guessed sliders.\n•  Cached for 24 hours so repeat clinic visits start instantly.",
             body_size=10.2)
    add_card(s, 6.76, 2.86, 5.88, 2.54, kicker="2 · Live Contact & Honesty Guard  (Every Pulse)",
             title="Protects Every Test From Bad Data",
             body="✓  Light Toe Touch: Motor moves freely — counted cleanly.\n⚠  Pressed Too Hard: Auto-pauses until you lighten touch.\n✓  Adaptive Bayesian Exam: Finds threshold in ~12–16 pulses.\n✓  Silent Catch Trials: Zero-vibration checks catch guessing live.",
             body_size=10.2)
    # Stanford University AUC comparison card with real emblem
    add_rect(s, 0.48, 5.74, 5.36, 1.08, fill=WHITE, border=BORDER, rounded=True)
    sbar = s.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(0.48), Inches(5.82), Inches(0.06), Inches(0.92))
    sbar.fill.solid(); sbar.fill.fore_color.rgb = INK; sbar.line.fill.background()
    s.shapes.add_picture(str(ASSETS / "stanford_emblem.png"), Inches(0.64), Inches(5.88), height=Inches(0.80))
    add_text(s, 1.32, 5.86, 4.35, 0.20, "STANFORD CHARM LAB · JDST 2026 (N = 68)", size=7.8, bold=True, color=INK)
    add_text(s, 1.32, 6.13, 0.65, 0.20, "80 Hz", size=8.6, bold=True, color=INK)
    add_rect(s, 1.98, 6.15, 2.95, 0.16, fill=BORDER_LIGHT, border=None, rounded=True)
    add_rect(s, 1.98, 6.15, 2.95 * 0.86, 0.16, fill=EMERALD, border=None, rounded=True)
    add_text(s, 5.02, 6.12, 0.72, 0.20, "AUC 0.86", size=8.4, bold=True, color=EMERALD)
    add_text(s, 1.32, 6.42, 0.65, 0.20, "230 Hz", size=8.6, bold=True, color=INK3)
    add_rect(s, 1.98, 6.44, 2.95, 0.16, fill=BORDER_LIGHT, border=None, rounded=True)
    add_rect(s, 1.98, 6.44, 2.95 * 0.67, 0.16, fill=RGBColor(0x9C, 0xA3, 0xAF), border=None, rounded=True)
    add_text(s, 5.02, 6.41, 0.72, 0.20, "AUC 0.67", size=8.4, bold=True, color=INK2)

    add_card(s, 6.02, 5.74, 3.32, 1.08, kicker="Hardware Honesty", body="Flags limited or flat phone motors transparently instead of faking scores.", fill=PANEL, body_size=9.4)
    add_card(s, 9.52, 5.74, 3.33, 1.08, kicker="Zero False Normals", body="Missing max vibration always flags elevated risk for clinic review.", fill=PANEL, body_size=9.4)

    # 6. GOOGLE LITERT FOR GYRO & ACCEL
    s = prs.slides.add_slide(blank)
    add_chrome(s, 6, "Google On-Device AI for Motion Sensor Accuracy",
               "Sparsh AI · AI cleans sensor noise — deterministic math always owns the clinical screening score.")
    add_eyebrow_title(s, "Hybrid Motion Intelligence", "Sharpening Gyro & Accelerometer With ", "Google LiteRT.", size=25.5, asize=28.5)
    add_pill(s, 10.42, 1.08, 2.43, "Physics First · AI Bounded", fg=AMBER, bg=AMBER_SOFT, border=RGBColor(0x9C, 0xA3, 0xAF))

    add_rect(s, 0.48, 1.68, 12.37, 2.38, fill=PANEL, border=BORDER, rounded=True)
    add_text(s, 0.72, 1.84, 8.0, 0.22, "TWO-STAGE SENSOR FUSION PIPELINE · 400–500 SAMPLES / SECOND", size=8.4, bold=True, color=TEAL)
    add_card(s, 0.72, 2.18, 2.55, 1.60, kicker="Step 1 · Raw Sensors", title="Gyro + Accel",
             body="400–500 Hz live stream\nfrom phone motion chip", kicker_color=COBALT, title_size=13.5, body_size=9.8)
    add_card(s, 3.58, 2.18, 2.75, 1.60, kicker="● Live Today", title="Physics Filter",
             body="Spike removal &\n3D tilt lock", fill=EMERALD_SOFT, border=EMERALD, kicker_color=EMERALD, body_color=INK2, title_size=13.5, body_size=9.8)
    add_card(s, 6.64, 2.12, 3.12, 1.72, kicker="Next · Google LiteRT AI", title="Tiny Signal Denoiser",
             body="Removes drift, tremor &\nfloor noise on NPU / GPU", fill=AMBER_SOFT, border=AMBER, kicker_color=AMBER, body_color=AMBER_TEXT, title_size=13.5, body_size=9.8)
    add_card(s, 10.07, 2.18, 2.55, 1.60, kicker="Trusted Results", title="Clean Metrics",
             body="Balance sway &\nnerve threshold", fill=DARK, border=DARK_BORDER, kicker_color=MINT, title_color=WHITE, body_color=DARK_MUTED, title_size=13.5, body_size=9.8)
    for ax in (3.30, 6.36, 9.79):
        arr = s.shapes.add_shape(MSO_SHAPE.RIGHT_ARROW, Inches(ax), Inches(2.90), Inches(0.25), Inches(0.18))
        arr.fill.solid(); arr.fill.fore_color.rgb = TEAL; arr.line.fill.background()

    add_card(s, 0.48, 4.24, 3.98, 1.98, title="1. Fixes Gyro Drift",
             body="Phone gyroscopes slowly drift during 15-second eyes-closed balance holds. A tiny LiteRT model corrects drift within strict safe bounds.",
             pill=("Roadmap", AMBER, AMBER_SOFT, RGBColor(0x9C, 0xA3, 0xAF)), body_size=10.2)
    add_card(s, 4.67, 4.24, 3.98, 1.98, title="2. Filters Hand Tremor & Noise",
             body="Separates true body sway from breaths, clothing rustle, and floor rumble — isolating the exact vibration band we care about.",
             pill=("Roadmap", AMBER, AMBER_SOFT, RGBColor(0x9C, 0xA3, 0xAF)), body_size=10.2)
    add_card(s, 8.87, 4.24, 3.98, 1.98, title="3. Learns Real Contact Patterns",
             body="Our physics contact guard works live today. Next, our built-in trace recorder collects real phone data to train smarter edge detection.",
             pill=("Rule Live", EMERALD, EMERALD_SOFT, RGBColor(0xD1, 0xD5, 0xDB)), body_size=10.2)
    add_banner(s, 6.40, "Honest Roadmap: Physics filters and 3D balance run live today (64 automated tests). LiteRT denoising is next — no unverified accuracy claims.", amber=True)

    # 7. PLANTAR VISION
    s = prs.slides.add_slide(blank)
    add_chrome(s, 7, "Plantar Vision & Relative Optical Perfusion",
               "Sparsh AI · Camera permission stays isolated on the Plantar Vision branch; Core build stays camera-free.")
    add_eyebrow_title(s, "Visual Foot Companion", "Spotting Early Sole Changes With ", "Phone Optics.")
    add_pill(s, 9.75, 1.08, 3.10, "GPU Accelerated · Preview Branch", fg=COBALT, bg=COBALT_SOFT, border=RGBColor(0xD1, 0xD5, 0xDB))
    add_rect(s, 0.48, 1.66, 12.37, 4.62, fill=PANEL, border=BORDER, rounded=True)
    add_picture_cover(s, ASSETS / "plantar_perfusion.jpg", 0.68, 1.88, 6.32, 4.18)
    add_card(s, 7.20, 1.88, 5.44, 1.12, kicker="Why Pair With Nerve Testing",
             title="Patients often can’t feel a sore they can’t see.",
             body="Standard diabetic foot screening pairs sensation tests with visual sole checks to catch unnoticed hotspots early.", body_size=9.6)
    add_card(s, 7.20, 3.12, 5.44, 1.32, kicker="Live Flash-Pair Capture & Review",
             title="Side-by-Side Photo + Perfusion Map",
             body="✓  Flash-On / Off pair cancels room lighting automatically.\n✓  Instant Review & Retake right inside the camera screen.\n✓  Palm Blanching Demo proves live color-shift on stage.", body_size=9.5)
    add_card(s, 7.20, 4.56, 5.44, 1.04, title="Wound Detection Model",
             body="On-device LiteRT pipeline (NPU → GPU → CPU) and optional ₹10 coin size scale are wired and tested — ready for FUSeg/AZH weights.",
             fill=AMBER_SOFT, border=RGBColor(0x9C, 0xA3, 0xAF), body_color=AMBER_TEXT,
             pill=("Training Next", AMBER, AMBER_SOFT, RGBColor(0x9C, 0xA3, 0xAF)), body_size=9.2)
    add_rect(s, 7.20, 5.70, 5.44, 0.36, fill=AMBER_SOFT, border=RGBColor(0x9C, 0xA3, 0xAF), rounded=True)
    add_text(s, 7.34, 5.75, 5.16, 0.26, "Clear Label: Relative optical index — NOT °C and NOT SpO2.", size=8.8, bold=True, color=AMBER_TEXT, valign=MSO_ANCHOR.MIDDLE)
    add_banner(s, 6.42, "Clinical context: Catching early plantar changes alongside vibration loss helps refer silent-neuropathy patients sooner.")

    # 8. GEMMA 3n
    s = prs.slides.add_slide(blank)
    add_chrome(s, 8, "Private Offline AI · Google Gemma 3n",
               "Sparsh AI · Built on pure Kotlin + Jetpack Compose + OpenGL ES 3.2 + Google LiteRT-LM.")
    add_eyebrow_title(s, "Safe, Private On-Device AI", "Google Gemma 3n Explains Results. ", "Never Invents Them.", size=26, asize=29)
    add_rect(s, 0.48, 1.66, 12.37, 4.62, fill=PANEL, border=BORDER, rounded=True)
    add_card(s, 0.68, 1.88, 2.38, 1.46, kicker="Step 1 · Sense", title="Phone Hardware",
             body="Vibration motor, motion sensors & camera capture clean raw signals.", body_size=9.2)
    add_card(s, 3.20, 1.88, 2.38, 1.46, kicker="Step 2 · Score", title="Pure Math Core",
             body="Deterministic formulas compute every score, flag, and risk tier.", fill=TEAL_SOFT, border=RGBColor(0xD1, 0xD5, 0xDB), body_size=9.2)
    add_card(s, 5.72, 1.88, 2.38, 1.46, kicker="Step 3 · Explain", title="Gemma 3n AI",
             body="Turns verified scores into warm, plain English & Hindi guidance.", fill=DARK, border=DARK_BORDER, kicker_color=MINT, title_color=WHITE, body_color=DARK_MUTED, body_size=9.2)

    add_rect(s, 0.68, 3.48, 7.42, 1.46, fill=WHITE, border=BORDER, rounded=True)
    add_text(s, 0.88, 3.60, 6.2, 0.22, "HARD MEMORY BARRIER (ZERO CRASHES ON ANY PHONE)", size=8.4, bold=True, color=TEAL)
    add_card(s, 0.88, 3.90, 2.12, 0.86, kicker="Phase A · Exam", body="Sensors & camera active",
             fill=EMERALD_SOFT, border=EMERALD, kicker_color=EMERALD, body_color=INK2, body_size=9.0)
    add_card(s, 3.30, 3.86, 2.18, 0.94, kicker="Clean Handoff", body="All hardware closed\n& memory freed",
             fill=AMBER_SOFT, border=AMBER, kicker_color=AMBER, body_color=AMBER_TEXT, body_size=8.6)
    add_card(s, 5.78, 3.90, 2.12, 0.86, kicker="Phase B · AI Guide", body="Gemma 3n loads offline",
             fill=INDIGO_SOFT, border=INDIGO, kicker_color=INDIGO, body_color=INK2, body_size=9.0)
    for ax in (3.03, 5.51):
        arr = s.shapes.add_shape(MSO_SHAPE.RIGHT_ARROW, Inches(ax), Inches(4.24), Inches(0.24), Inches(0.16))
        arr.fill.solid(); arr.fill.fore_color.rgb = TEAL; arr.line.fill.background()

    add_card(s, 0.68, 5.08, 2.38, 0.98, kicker="Locked Numbers", body="AI can never change a threshold, balance score, or risk tier.", body_size=9.1)
    add_card(s, 3.20, 5.08, 2.38, 0.98, kicker="Built-In Guardrails", body="Blocks diagnoses or drug doses; templates work offline.", body_size=9.1)
    add_card(s, 5.72, 5.08, 2.38, 0.98, kicker="Tiny 26 MB App", body="Optional AI pack downloads once; app stays fast & light.", body_size=9.1)
    add_picture_cover(s, ASSETS / "gemma_silicon.jpg", 8.32, 1.88, 4.32, 4.18)
    add_banner(s, 6.42, "Privacy by Design: No internet permission, no cloud backups, no tracking SDKs — aligned with India’s DPDP Act 2023 principles.")

    # 9. TRENDS & PDF
    s = prs.slides.add_slide(blank)
    add_chrome(s, 9, "Longitudinal Tracking & Doctor-Ready Reports",
               "Sparsh AI · Every report exports straight from your phone — zero servers in the middle.")
    add_eyebrow_title(s, "Actionable Follow-Through", "6-Month Trends & ", "1-Tap Doctor PDF.")
    add_pill(s, 9.35, 1.08, 1.12, "<15 V* Normal", fg=EMERALD, bg=EMERALD_SOFT, border=RGBColor(0xD1, 0xD5, 0xDB), size=7.0)
    add_pill(s, 10.55, 1.08, 1.10, "15–25 V* Watch", fg=AMBER, bg=AMBER_SOFT, border=RGBColor(0x9C, 0xA3, 0xAF), size=7.0)
    add_pill(s, 11.73, 1.08, 1.12, ">25 V* Review", fg=WHITE, bg=DARK, border=DARK_BORDER, size=7.0)

    add_rect(s, 0.48, 1.66, 12.37, 4.62, fill=PANEL, border=BORDER, rounded=True)
    add_phone(s, ASSETS / "ui_pdf_preview.png", 0.86, 1.92, 1.92, 3.84, caption="1-Page A4 Doctor PDF")
    add_phone(s, ASSETS / "ui_trends.png", 3.16, 1.92, 1.92, 3.84, caption="6-Month Drift Chart")
    add_card(s, 5.56, 1.96, 7.04, 1.24, kicker="01 · Spot Decline Early", title="Trends beat one-off numbers.",
             body="Watching monthly checks together highlights subtle shifts early (like 10.8 → 14.2 V*) so doctors act before an ulcer starts.", body_size=10.2)
    add_card(s, 5.56, 3.34, 7.04, 1.24, kicker="02 · Tamper-Proof Sharing", title="Verified PDF + Offline QR Code",
             body="Packs every reading, balance ellipse, symptom flag, digital integrity stamp, and an offline health-record QR ready for clinic scan or WhatsApp.", body_size=10.2)
    add_card(s, 5.56, 4.72, 7.04, 1.24, kicker="03 · Everyday Care Habits", title="Clear English & Hindi Guidance",
             body="Turns complex numbers into simple daily steps — mirror foot checks, comfortable footwear, and monthly reminders — read aloud offline.",
             fill=TEAL_SOFT, border=RGBColor(0xD1, 0xD5, 0xDB), body_size=10.2)
    add_banner(s, 6.42, "Sample Transparency: Built-in demo reports carry a clear watermark so illustrative history is never mistaken for a real patient test.")

    # 10. 12 FEATURES
    s = prs.slides.add_slide(blank)
    add_chrome(s, 10, "Complete Platform Features",
               "Sparsh AI · Browse the exact same filterable checklist (All / Live / Roadmap) inside the app’s Guide tab.")
    add_eyebrow_title(s, "Synced With the In-App Guide", "12 Features — ", "9 Live Today, 3 Next.")
    add_pill(s, 10.02, 1.08, 1.25, "● 9 Live", fg=EMERALD, bg=EMERALD_SOFT, border=RGBColor(0xD1, 0xD5, 0xDB))
    add_pill(s, 11.38, 1.08, 1.47, "◌ 3 Roadmap", fg=AMBER, bg=AMBER_SOFT, border=RGBColor(0x9C, 0xA3, 0xAF))

    add_rect(s, 0.48, 1.66, 12.37, 4.62, fill=PANEL, border=BORDER, rounded=True)
    feats = [
        ("1. 2-Sec Motor Calibration", "Measures each phone’s real vibration force and deadzone automatically.", False, "Live"),
        ("2. Adaptive Nerve Exam", "Bayesian threshold test finishes fast with a real confidence range.", False, "Live"),
        ("3. Touch & Guessing Guards", "Pauses hard presses; silent checks catch accidental button taps.", False, "Live"),
        ("4. 3D Balance Sway Test", "15s eyes-open & eyes-closed check works at any phone tilt angle.", False, "Live"),
        ("5. Plantar Perfusion Scan", "Flash-pair foot photo with live GPU perfusion map & instant review.", False, "Live*"),
        ("6. Gemma 3n AI Care Guide", "Explains results offline in English & Hindi with voice read-aloud.", False, "Live*"),
        ("7. Diabetes Risk & Safety Flags", "MDRF score, symptom overrides, and high-risk alerts built right in.", False, "Live"),
        ("8. Doctor PDF & Health QR", "1-tap printable A4 report, trend chart, and tamper-checked offline QR.", False, "Live"),
        ("9. 0-Byte Vault & Live HUD", "Local storage with live offline & speed proof overlay.", False, "Live"),
        ("10. LiteRT Motion Denoiser", "Tiny on-device model to cancel gyro drift, tremor & floor rumble.", True, "Next"),
        ("11. Wound Segmentation AI", "Trained foot-ulcer weights with ₹10 coin size measurement.", True, "Next"),
        ("12. iQOO 16 Waves & OPD Trial", "Low-frequency envelope waves + hospital biothesiometer study.", True, "Next"),
    ]
    cw, ch, gx, gy = 3.92, 0.98, 0.14, 0.11
    for i, (t, d, rm, st) in enumerate(feats):
        r, c = divmod(i, 3)
        add_card(s, 0.66 + c * (cw + gx), 1.84 + r * (ch + gy), cw, ch, title=t, body=d,
                 fill=AMBER_SOFT if rm else WHITE, border=RGBColor(0x9C, 0xA3, 0xAF) if rm else BORDER,
                 body_color=AMBER_TEXT if rm else INK2, title_size=11.0, body_size=9.1,
                 pill=(st, AMBER if rm else EMERALD, AMBER_SOFT if rm else EMERALD_SOFT,
                       RGBColor(0x9C, 0xA3, 0xAF) if rm else RGBColor(0xD1, 0xD5, 0xDB)))
    add_banner(s, 6.42, "*Plantar scan ships on the dedicated Vision preview build. Gemma 3n runs with an optional offline model pack; curated Hindi/English guides run automatically otherwise.")

    # 11. 30s STAGE DEMO
    s = prs.slides.add_slide(blank)
    add_chrome(s, 11, "30-Second Live Stage Demo",
               "Sparsh AI · Built-in demo replay mode ensures judges can explore every flow on any device.")
    add_eyebrow_title(s, "Built to Never Fail Live", "Judge-Proof in ", "30 Seconds Flat.")
    add_rect(s, 0.48, 1.66, 12.37, 4.16, fill=PANEL, border=BORDER, rounded=True)
    demo_steps = [
        ("0:00 – 0:15 · Step 1", TEAL, TEAL_SOFT, "Fingertip Try-It",
         "Hand the phone straight to a judge. Touching one corner to their fingertip runs a real 30-second sensitivity sweep on the spot.",
         "Noise-Proof: Works smoothly in loud auditoriums.", False),
        ("0:15 – 0:22 · Step 2", COBALT, COBALT_SOFT, "Silent Catch Test",
         "A zero-vibration pulse plays mid-test. Honest answers flash “0% Sham Verified” — guessing flags the test for retest.",
         "Lighting-Proof: No camera framing needed on stage.", False),
        ("0:22 – 0:30 · Step 3", EMERALD, EMERALD_SOFT, "Airplane Mode Proof",
         "Tap HUD in Airplane Mode to watch live FPS, RAM, sensor rate, and 0 Bytes Sent update in real time over every screen.",
         "Wi-Fi-Proof: 100% offline — zero network permissions.", True),
    ]
    for i, (tag, fg, bg, st, sb, sf, dk) in enumerate(demo_steps):
        sx = 0.72 + i * 3.22
        add_rect(s, sx, 1.92, 3.04, 3.64, fill=DARK if dk else WHITE, border=DARK_BORDER if dk else BORDER, rounded=True)
        add_pill(s, sx + 0.18, 2.12, 1.72, tag, fg=fg, bg=bg, size=7.2)
        add_text(s, sx + 0.18, 2.54, 2.68, 0.36, st, size=15.0, bold=True, color=WHITE if dk else INK)
        add_text(s, sx + 0.18, 2.98, 2.68, 1.54, sb, size=10.5, color=DARK_MUTED if dk else INK2, line_spacing=1.30)
        add_rect(s, sx + 0.18, 4.72, 2.68, 0.64,
                 fill=RGBColor(0x1F, 0x29, 0x37) if dk else PANEL,
                 border=RGBColor(0x37, 0x41, 0x51) if dk else BORDER, rounded=True)
        add_text(s, sx + 0.28, 4.78, 2.48, 0.52, sf, size=8.8, color=DARK_MUTED if dk else INK2, valign=MSO_ANCHOR.MIDDLE)
    add_phone(s, ASSETS / "ui_results.png", 10.62, 1.92, 1.76, 3.50, caption="Instant 3-Ring Summary")
    add_kpis(s, 5.98, [
        (EMERALD, "64 / 64", "Automated tests passing"),
        (COBALT, "26 MB", "Compact release Android APK"),
        (INDIGO, "4 Brands", "Real-phone hardware verified"),
        (TEAL, "1-Tap PDF", "Ready for doctors instantly"),
    ])

    # 12. ROADMAP & SCORECARD
    s = prs.slides.add_slide(blank)
    add_chrome(s, 12, "Impact, Rollout & Judging Alignment",
               "Sparsh AI · github.com/iQOO-Builder-Cup/SparshAI · Screening prototype, not a clinical diagnosis.")
    add_eyebrow_title(s, "From Living Rooms to Rural Clinics", "Scale Plan & ", "100-Point Scorecard.")
    add_pill(s, 10.75, 1.08, 2.10, "100 / 100 Covered", fg=EMERALD, bg=EMERALD_SOFT, border=RGBColor(0xD1, 0xD5, 0xDB))

    add_card(s, 0.48, 1.64, 3.98, 1.12, kicker="Families · B2C", title="Monthly Home Checks",
             body="Free 90s screening for parents, with private multi-profile trend tracking.", body_size=9.5)
    add_card(s, 4.67, 1.64, 3.98, 1.12, kicker="Public Health · B2G", title="ASHA & Rural Clinics",
             body="Offline patient queues & scannable QR summaries — zero internet needed.", body_size=9.5)
    add_card(s, 8.87, 1.64, 3.98, 1.12, kicker="Hospitals · B2B", title="OPD Pre-Triage",
             body="Flags elevated nerve thresholds in waiting rooms with printable A4 briefs.", body_size=9.5)

    add_rect(s, 0.48, 2.88, 12.37, 1.18, fill=PANEL, border=BORDER, rounded=True)
    add_text(s, 0.68, 2.97, 7.0, 0.20, "3-PHASE PATH TO CLINICAL IMPACT  (NOW → 90 DAYS → SCALE)", size=8.0, bold=True, color=TEAL)
    add_card(s, 0.68, 3.20, 3.88, 0.72, kicker="Phase 1 · Now", title="Working MVP",
             body="Nerve test, balance, plantar preview, AI guide & PDF live today.", title_size=10.4, body_size=8.6)
    add_card(s, 4.72, 3.20, 3.88, 0.72, kicker="Phase 2 · 90 Days", title="Clinic Study & ML",
             body="Benchmark vs. hospital machines; train motion & wound models.", title_size=10.4, body_size=8.6)
    add_card(s, 8.76, 3.20, 3.88, 0.72, kicker="Phase 3 · Scale", title="India Rollout",
             body="Regional languages across Tier-2/3 clinics, camps & homes.", title_size=10.4, body_size=8.6)

    rows = [
        ("Technical Merit (Tie-Breaker)", "35", "64/64 passing tests, strict memory barrier, real multi-OEM motor probe & LiteRT sensor roadmap."),
        ("Innovation", "20", "First offline phone suite pairing nerve calibration, honesty checks, 3D balance, sole optics & Gemma 3n."),
        ("Business Viability", "20", "237M+ Indian adults at ₹0 extra hardware cost, Hindi/English UX & clear home, clinic, and camp reach."),
        ("Phone Readiness", "15", "Purpose-built for iQOO 16 silicon while adapting gracefully across everyday Android devices."),
        ("Presentation & Demo", "10", "30s fingertip stage demo, live offline HUD, real product UI screens & 1-tap A4 doctor PDF."),
    ]
    tbl = s.shapes.add_table(len(rows) + 1, 3, Inches(0.48), Inches(4.20), Inches(12.37), Inches(2.64)).table
    tbl.columns[0].width = Inches(3.25)
    tbl.columns[1].width = Inches(0.85)
    tbl.columns[2].width = Inches(8.27)
    for ci, htxt in enumerate(("JUDGING CRITERION", "PTS", "WHAT JUDGES CAN VERIFY LIVE IN SPARSH AI")):
        c = tbl.cell(0, ci)
        c.fill.solid(); c.fill.fore_color.rgb = PANEL
        p = c.text_frame.paragraphs[0]
        p.alignment = PP_ALIGN.CENTER if ci == 1 else PP_ALIGN.LEFT
        r = p.add_run(); r.text = htxt; r.font.name = FONT; r.font.size = Pt(8.8); r.font.bold = True; r.font.color.rgb = TEAL
    for ri, (cr, pt, pr) in enumerate(rows, start=1):
        for ci, val in enumerate((cr, pt, pr)):
            c = tbl.cell(ri, ci)
            c.fill.solid(); c.fill.fore_color.rgb = WHITE
            c.vertical_anchor = MSO_ANCHOR.MIDDLE
            p = c.text_frame.paragraphs[0]
            p.alignment = PP_ALIGN.CENTER if ci == 1 else PP_ALIGN.LEFT
            r = p.add_run(); r.text = val; r.font.name = FONT
            r.font.size = Pt(12.5 if ci == 1 else 9.8)
            r.font.bold = ci in (0, 1)
            r.font.color.rgb = TEAL if ci == 1 else (INK if ci == 0 else INK2)

    prs.save(str(OUT_PPTX))
    print(f"Saved {OUT_PPTX} ({OUT_PPTX.stat().st_size:,} bytes, {len(prs.slides)} slides)")


if __name__ == "__main__":
    build()
