"""
Builds Sparsh_2.0_Pitch_Deck_Landscape.pptx (12 slides, 16:9 widescreen, fully editable native PowerPoint)
matching the clean white/teal/slate clinical-blueprint visual system of the original Sparsh PDF.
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
OUT_PPTX = ROOT.parent / "Sparsh_2.0_Pitch_Deck_Landscape.pptx"

# Palette
WHITE = RGBColor(0xFF, 0xFF, 0xFF)
PANEL = RGBColor(0xF6, 0xF9, 0xFB)
BORDER = RGBColor(0xDC, 0xE4, 0xEC)
BORDER_LIGHT = RGBColor(0xED, 0xF1, 0xF5)
INK = RGBColor(0x0F, 0x17, 0x2A)
INK2 = RGBColor(0x47, 0x55, 0x69)
INK3 = RGBColor(0x64, 0x74, 0x8B)
TEAL = RGBColor(0x0F, 0x76, 0x6E)
TEAL_SOFT = RGBColor(0xE6, 0xF6, 0xF3)
TEAL_DOT = RGBColor(0x99, 0xD5, 0xCD)
EMERALD = RGBColor(0x04, 0x78, 0x57)
EMERALD_SOFT = RGBColor(0xE9, 0xF7, 0xF0)
COBALT = RGBColor(0x1D, 0x4E, 0xD8)
COBALT_SOFT = RGBColor(0xEF, 0xF6, 0xFF)
INDIGO = RGBColor(0x43, 0x38, 0xCA)
INDIGO_SOFT = RGBColor(0xEE, 0xF2, 0xFF)
AMBER = RGBColor(0xB4, 0x53, 0x09)
AMBER_SOFT = RGBColor(0xFE, 0xF5, 0xE7)
AMBER_TEXT = RGBColor(0x78, 0x35, 0x0F)
CORAL = RGBColor(0xBE, 0x12, 0x3C)
CORAL_SOFT = RGBColor(0xFD, 0xF2, 0xF4)
DARK = RGBColor(0x0B, 0x14, 0x24)
DARK_BORDER = RGBColor(0x1E, 0x29, 0x3B)
DARK_MUTED = RGBColor(0xCB, 0xD5, 0xE1)
MINT = RGBColor(0x5E, 0xEA, 0xD4)

FONT = "Helvetica Neue"
TOTAL_SLIDES = 12


def new_deck() -> Presentation:
    prs = Presentation()
    prs.slide_width = Inches(13.333)
    prs.slide_height = Inches(7.5)
    return prs


def add_rect(slide, x, y, w, h, fill=WHITE, border=BORDER, border_pt=0.9, rounded=True):
    shape_type = MSO_SHAPE.ROUNDED_RECTANGLE if rounded else MSO_SHAPE.RECTANGLE
    s = slide.shapes.add_shape(shape_type, Inches(x), Inches(y), Inches(w), Inches(h))
    if rounded:
        s.adjustments[0] = 0.04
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
    tf.margin_left = Inches(0)
    tf.margin_right = Inches(0)
    tf.margin_top = Inches(0)
    tf.margin_bottom = Inches(0)
    tf.vertical_anchor = valign
    p = tf.paragraphs[0]
    p.alignment = align
    p.line_spacing = line_spacing
    run = p.add_run()
    run.text = text
    run.font.name = FONT
    run.font.size = Pt(size)
    run.font.bold = bold
    run.font.italic = italic
    run.font.color.rgb = color
    return tb


def add_pill(slide, x, y, w, text, fg=TEAL, bg=TEAL_SOFT, border=None, size=8.0):
    s = slide.shapes.add_shape(MSO_SHAPE.ROUNDED_RECTANGLE, Inches(x), Inches(y), Inches(w), Inches(0.27))
    s.adjustments[0] = 0.48
    s.fill.solid()
    s.fill.fore_color.rgb = bg
    if border is not None:
        s.line.color.rgb = border
        s.line.width = Pt(0.75)
    else:
        s.line.fill.background()
    s.shadow.inherit = False
    tf = s.text_frame
    tf.margin_left = Inches(0.06)
    tf.margin_right = Inches(0.06)
    tf.margin_top = Inches(0)
    tf.margin_bottom = Inches(0)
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
    """Centers and crops image aspect-ratio-safely to fill (w, h) cleanly."""
    with Image.open(img_path) as im:
        iw, ih = im.size
    target_r = w / h
    img_r = iw / ih
    pic = slide.shapes.add_picture(str(img_path), Inches(x), Inches(y), Inches(w), Inches(h))
    if img_r > target_r:
        crop = (img_r - target_r) / (2 * img_r)
        pic.crop_left = crop
        pic.crop_right = crop
    elif img_r < target_r:
        crop = (target_r - img_r) / (2 * target_r)
        pic.crop_top = crop
        pic.crop_bottom = crop
    return pic


def add_phone_mockup(slide, img_path: pathlib.Path, x, y, w, h, caption=None, sub=None):
    add_rect(slide, x, y, w, h, fill=INK, border=RGBColor(0x33, 0x41, 0x55), border_pt=1.4, rounded=True)
    pad = 0.065
    add_picture_cover(slide, img_path, x + pad, y + pad, w - 2 * pad, h - 2 * pad)
    if caption:
        add_text(slide, x - 0.15, y + h + 0.08, w + 0.30, 0.24, caption, size=9.8, bold=True, align=PP_ALIGN.CENTER)
    if sub:
        add_text(slide, x - 0.20, y + h + 0.29, w + 0.40, 0.22, sub, size=8.4, color=INK2, align=PP_ALIGN.CENTER)


def add_chrome(slide, idx: int, sub: str, foot: str):
    # Top line
    ln_top = slide.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(0.48), Inches(0.66), Inches(12.37), Inches(0.012))
    ln_top.fill.solid(); ln_top.fill.fore_color.rgb = BORDER_LIGHT; ln_top.line.fill.background()

    # Logo rings
    o1 = slide.shapes.add_shape(MSO_SHAPE.OVAL, Inches(0.48), Inches(0.28), Inches(0.26), Inches(0.26))
    o1.fill.background(); o1.line.color.rgb = TEAL; o1.line.width = Pt(1.8)
    o2 = slide.shapes.add_shape(MSO_SHAPE.OVAL, Inches(0.55), Inches(0.35), Inches(0.12), Inches(0.12))
    o2.fill.solid(); o2.fill.fore_color.rgb = INK; o2.line.fill.background()

    add_text(slide, 0.84, 0.29, 1.35, 0.26, "SPARSH 2.0", size=10.5, bold=True, color=INK)
    add_text(slide, 2.02, 0.30, 5.8, 0.24, f"·   {sub}", size=9.8, color=INK3)

    # Progress dots
    dot_x = 10.78
    for i in range(1, TOTAL_SLIDES + 1):
        w = 0.22 if i == idx else 0.075
        fill = TEAL if i == idx else (TEAL_DOT if i < idx else BORDER)
        d = slide.shapes.add_shape(MSO_SHAPE.ROUNDED_RECTANGLE, Inches(dot_x), Inches(0.37), Inches(w), Inches(0.075))
        d.adjustments[0] = 0.5
        d.fill.solid(); d.fill.fore_color.rgb = fill; d.line.fill.background()
        dot_x += w + 0.045
    add_text(slide, 12.18, 0.29, 0.68, 0.24, f"{idx:02d} / {TOTAL_SLIDES}", size=9.5, bold=True, color=INK2, align=PP_ALIGN.RIGHT)

    # Footer
    ln_bot = slide.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(0.48), Inches(7.00), Inches(12.37), Inches(0.012))
    ln_bot.fill.solid(); ln_bot.fill.fore_color.rgb = BORDER_LIGHT; ln_bot.line.fill.background()
    add_text(slide, 0.48, 7.08, 10.6, 0.26, foot, size=8.6, color=INK3)
    add_text(slide, 12.18, 7.08, 0.68, 0.26, f"{idx:02d} / {TOTAL_SLIDES}", size=8.6, bold=True, color=INK2, align=PP_ALIGN.RIGHT)


def add_heading(slide, kicker: str, title: str, lead: str | None = None, title_size=26):
    add_text(slide, 0.48, 0.80, 10.2, 0.22, kicker.upper(), size=8.5, bold=True, color=TEAL)
    add_text(slide, 0.48, 1.00, 11.4, 0.52, title, size=title_size, bold=True, color=INK)
    if lead:
        add_text(slide, 0.48, 1.50, 9.6, 0.42, lead, size=11.0, color=INK2)


def add_kpi_strip(slide, y, items):
    add_rect(slide, 0.48, y, 12.37, 0.82, fill=WHITE, border=BORDER, rounded=True)
    cw = 12.37 / len(items)
    for i, (dot_color, val, lbl) in enumerate(items):
        cx = 0.48 + i * cw
        if i > 0:
            sep = slide.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(cx), Inches(y + 0.16), Inches(0.012), Inches(0.50))
            sep.fill.solid(); sep.fill.fore_color.rgb = BORDER_LIGHT; sep.line.fill.background()
        dot = slide.shapes.add_shape(MSO_SHAPE.OVAL, Inches(cx + 0.22), Inches(y + 0.23), Inches(0.10), Inches(0.10))
        dot.fill.solid(); dot.fill.fore_color.rgb = dot_color; dot.line.fill.background()
        add_text(slide, cx + 0.38, y + 0.12, cw - 0.50, 0.34, val, size=18.5, bold=True, color=INK)
        add_text(slide, cx + 0.22, y + 0.48, cw - 0.36, 0.26, lbl, size=8.8, color=INK3)


def add_card_block(slide, x, y, w, h, kicker=None, title=None, body=None, fill=WHITE, border=BORDER,
                   kicker_color=TEAL, title_color=INK, body_color=INK2, title_size=11.5, body_size=9.5, pill=None):
    add_rect(slide, x, y, w, h, fill=fill, border=border, rounded=True)
    cy = y + 0.14
    if kicker:
        add_text(slide, x + 0.16, cy, w - 0.32, 0.18, kicker.upper(), size=7.6, bold=True, color=kicker_color)
        cy += 0.20
    if title:
        tw = w - (1.28 if pill else 0.32)
        add_text(slide, x + 0.16, cy, tw, 0.28, title, size=title_size, bold=True, color=title_color)
        if pill:
            ptxt, pfg, pbg, pbd = pill
            add_pill(slide, x + w - 1.16, cy - 0.02, 1.00, ptxt, fg=pfg, bg=pbg, border=pbd, size=7.2)
        cy += 0.27
    if body:
        add_text(slide, x + 0.16, cy, w - 0.32, h - (cy - y) - 0.12, body, size=body_size, color=body_color, line_spacing=1.24)


def add_note_strip(slide, y, text, amber=False):
    fill = AMBER_SOFT if amber else PANEL
    bd = RGBColor(0xF3, 0xCF, 0xA0) if amber else BORDER
    bar_c = AMBER if amber else TEAL
    txt_c = AMBER_TEXT if amber else INK2
    add_rect(slide, 0.48, y, 12.37, 0.42, fill=fill, border=bd, rounded=True)
    bar = slide.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(0.48), Inches(y + 0.06), Inches(0.055), Inches(0.30))
    bar.fill.solid(); bar.fill.fore_color.rgb = bar_c; bar.line.fill.background()
    add_text(slide, 0.65, y + 0.05, 12.05, 0.32, text, size=8.9, color=txt_c, valign=MSO_ANCHOR.MIDDLE)


def build():
    prs = new_deck()
    blank = prs.slide_layouts[6]

    # ---- SLIDE 1: COVER ----
    s = prs.slides.add_slide(blank)
    add_chrome(s, 1, "HealthTech Track · iQOO Builders Cup – India Edition",
               "Sparsh · Pocket Biothesiometer — Preventive screening & longitudinal trend tool; blood tests diagnose diabetes.")
    add_heading(s, "The Pocket Biothesiometer & Offline Foot Screener",
                "Sparsh 2.0 — 90s Nerve, Balance & Perfusion Check",
                "Turning flagship Android silicon — dual-axis LRA, 400–500 Hz IMU, Camera2 GLES 3.2 shaders & Google LiteRT / Gemma 3n — into an offline foot screener.",
                title_size=30)
    add_pill(s, 10.75, 1.04, 2.10, "Pure Kotlin · 0 Bytes Out", fg=TEAL, bg=TEAL_SOFT, border=RGBColor(0xB4, 0xE2, 0xDA))

    add_rect(s, 0.48, 2.04, 12.37, 3.82, fill=PANEL, border=BORDER, rounded=True)
    add_picture_cover(s, ASSETS / "india_screening.jpg", 0.68, 2.26, 5.55, 3.38)
    add_phone_mockup(s, ASSETS / "ui_home.png", 6.48, 2.22, 1.72, 3.46)
    add_card_block(s, 8.46, 2.28, 4.18, 1.66,
                   kicker="The Silent Reality",
                   title="Busy schedules skip clinic checkups.",
                   body="Silent diabetic nerve loss goes unfelt for years until a minor blister turns dangerous. Sparsh brings hospital-style screening home in 90 seconds at ₹0 extra hardware.",
                   title_size=13.5, body_size=9.8)
    add_pill(s, 8.62, 3.55, 1.25, "0 Clinic Queues", fg=EMERALD, bg=EMERALD_SOFT, border=RGBColor(0xB7, 0xE4, 0xCE), size=7.2)
    add_pill(s, 9.96, 3.55, 1.05, "90s At Home", fg=COBALT, bg=COBALT_SOFT, border=RGBColor(0xBF, 0xDB, 0xFE), size=7.2)

    add_card_block(s, 8.46, 4.08, 4.18, 1.54,
                   kicker="Peer-Reviewed Basis · Stanford CHARM (JDST 2026)",
                   body="Adenekan et al. (N = 68): Low-frequency SVPT (80 Hz) achieved ROC AUC = 0.86 vs 0.67 at 230 Hz. Sparsh targets 100–120 Hz FOAM (or FFT-logged native f0) plus 6-month drift tracking.",
                   fill=TEAL_SOFT, border=RGBColor(0xB4, 0xE2, 0xDA), body_color=RGBColor(0x13, 0x4E, 0x4A), body_size=9.6)

    add_kpi_strip(s, 6.02, [
        (TEAL, "90 s", "Offline screening cycle (30s stage demo)"),
        (COBALT, "₹0", "Extra hardware vs ₹15K–₹80K clinic machine"),
        (INDIGO, "80–120 Hz", "Target low-freq band · AUC 0.86 anchor"),
        (EMERALD, "0 bytes", "Cloud egress · INTERNET stripped from APK"),
    ])

    # ---- SLIDE 2: INDIA CRISIS ----
    s = prs.slides.add_slide(blank)
    add_chrome(s, 2, "The Crisis & Access Gap in India",
               "Sparsh · Pocket Biothesiometer — Preventive screening prototype, not a clinical diagnosis.")
    add_heading(s, "ICMR-INDIAB (The Lancet 2023) · IWGDF Benchmarks",
                "101 Million Diabetics. ~100,000 Preventable Amputations Every Year.", title_size=26)
    add_kpi_strip(s, 1.62, [
        (TEAL, "101M", "Adults with diabetes (11.4% prevalence)"),
        (AMBER, "136M", "Adults with prediabetes (15.3%)"),
        (COBALT, ">50%", "Undiagnosed or unscreened for nerve loss"),
        (CORAL, "~100K", "Amputations / year (~85% preventable)"),
    ])
    add_rect(s, 0.48, 2.60, 12.37, 3.68, fill=PANEL, border=BORDER, rounded=True)

    # TAM / SAM / SOM stacked native bars
    add_rect(s, 0.68, 2.80, 6.18, 3.28, fill=WHITE, border=BORDER, rounded=True)
    add_text(s, 0.90, 2.94, 4.8, 0.22, "THREE-TIER INDIA SCREENING REACH  (TAM → SOM)", size=8.5, bold=True, color=TEAL)
    add_card_block(s, 0.90, 3.26, 5.74, 0.72, kicker="TAM · 237M+ Adults",
                   body="101M living with diabetes + 136M prediabetes (ICMR-INDIAB national study)",
                   fill=COBALT_SOFT, border=COBALT, kicker_color=COBALT, body_size=9.5)
    add_card_block(s, 1.15, 4.08, 5.24, 0.72, kicker="SAM · 101M + ~150K Clinics / PHCs",
                   body="Diabetic adults + Ayushman Arogya Mandirs, camps & ASHA workers",
                   fill=TEAL_SOFT, border=TEAL, kicker_color=TEAL, body_size=9.5)
    add_card_block(s, 1.40, 4.90, 4.74, 0.72, kicker="SOM · Initial Pilot Wedge",
                   body="Tier-1/2 diabetology OPDs, families & NGO foot screening camps",
                   fill=DARK, border=DARK_BORDER, kicker_color=MINT, body_color=DARK_MUTED, body_size=9.5)

    add_card_block(s, 7.06, 2.80, 5.58, 1.04,
                   kicker="Hospital Biothesiometer", title="₹15,000 – ₹80,000",
                   body="Capital equipment locked in specialty OPDs; long queues block routine monthly checks.",
                   kicker_color=CORAL, title_size=15, pill=("Clinic Only", CORAL, CORAL_SOFT, RGBColor(0xFB, 0xCF, 0xE8)))
    add_card_block(s, 7.06, 3.96, 5.58, 1.04,
                   kicker="Sparsh Pocket Biothesiometer", title="₹0 Extra Hardware",
                   body="Runs on the smartphone already in hand: LRA nerve threshold + Romberg balance + Plantar scan.",
                   fill=DARK, border=DARK_BORDER, kicker_color=MINT, title_color=WHITE, body_color=DARK_MUTED,
                   title_size=15, pill=("Home & Camp", EMERALD, EMERALD_SOFT, None))
    add_card_block(s, 7.06, 5.12, 2.72, 0.96, kicker="01 · Clinical Cascade",
                   body="15–25% develop a foot ulcer; ~80% of non-traumatic amputations follow silent neuropathy.", fill=WHITE, body_size=9.0)
    add_card_block(s, 9.92, 5.12, 2.72, 0.96, kicker="02 · Early Window",
                   body="Up to 85% are preventable with routine large-fiber screening & visual sole inspection.", fill=WHITE, body_size=9.0)

    add_note_strip(s, 6.42, "Clinical Sources: ICMR-INDIAB (The Lancet Diabetes & Endocrinology, 2023) · IWGDF lifetime ulcer & prevention benchmarks · MDRF IDRS (Mohan et al.).")

    # ---- SLIDE 3: REAL PRODUCT UI ----
    s = prs.slides.add_slide(blank)
    add_chrome(s, 3, "Actual Shipped Android UI · Jetpack Compose",
               "Sparsh · Pure Kotlin + Material 3 Jetpack Compose · Instrument Serif & Plus Jakarta Sans editorial system.")
    add_heading(s, "Effortless Consumer UX · Calibrated Psychophysics Inside",
                "Real Product Screens — Built & Running Today", title_size=26)
    add_pill(s, 9.65, 1.04, 3.20, "Illustrative Sample · Ramesh (58M)", fg=COBALT, bg=COBALT_SOFT, border=RGBColor(0xBF, 0xDB, 0xFE))
    add_rect(s, 0.48, 1.66, 12.37, 4.62, fill=PANEL, border=BORDER, rounded=True)
    screens = [
        ("ui_intake.png", "01 · Risk & IDRS Intake", "MDRF IDRS (70/100) + DNS overrides"),
        ("ui_guide.png", "02 · Posture & Guide", "Light hallux touch + 12-feature matrix"),
        ("ui_results.png", "03 · 3-Ring Summary", "g RMS, μm, dB, 95% CI & Sham Catch"),
        ("ui_trends.png", "04 · 6-Month Drift", "Interactive CI chart & visit log"),
    ]
    for i, (fname, cap, sub) in enumerate(screens):
        px = 0.92 + i * 3.04
        add_phone_mockup(s, ASSETS / fname, px, 1.88, 1.90, 3.82, caption=cap, sub=sub)
    add_note_strip(s, 6.42, "Accessibility & Language: ≥ 56 dp touch targets, physical Volume+/Vol− answering, optional Hindi/English UI & offline TTS read-aloud. Values shown are from Sample · Ramesh.")

    # ---- SLIDE 4: FLAGSHIP SILICON ----
    s = prs.slides.add_slide(blank)
    add_chrome(s, 4, "Purpose-Built for Flagship Android & iQOO 16 Silicon",
               "Sparsh · Target finale silicon: iQOO 16 (Snapdragon 8 Elite Gen 6 · Adreno 850 · Hexagon NPU).")
    add_heading(s, "Turning Gaming Silicon Into a Pocket Clinical Instrument",
                "iQOO 16 Dual-Axis LRA, Adreno GPU & Hexagon NPU", title_size=26)
    add_rect(s, 0.48, 1.66, 12.37, 4.62, fill=PANEL, border=BORDER, rounded=True)
    add_picture_cover(s, ASSETS / "imu_lra_neural.jpg", 0.68, 1.86, 6.26, 4.22)
    add_card_block(s, 7.14, 1.86, 5.50, 0.98, title="091640 X+Z Dual-Axis LRA (576 mm³)",
                   body="Warhammer Max dual-axis cavity combines X+Z actuation—unlocking Android 16 BasicEnvelopeBuilder FOAM paths unavailable on standard single-axis phones.",
                   pill=("Haptics", TEAL, TEAL_SOFT, RGBColor(0xB4, 0xE2, 0xDA)), body_size=9.1)
    add_card_block(s, 7.14, 2.94, 5.50, 0.98, title="Adreno 850 GPU · OpenGL ES 3.2 GLSL",
                   body="Zero-copy SurfaceTexture fragment shaders render live relative optical perfusion Δ overlays alongside real-time 60–120 fps sway and posterior plots.",
                   pill=("GPU Optics", COBALT, COBALT_SOFT, RGBColor(0xBF, 0xDB, 0xFE)), body_size=9.1)
    add_card_block(s, 7.14, 4.02, 5.50, 0.98, title="400–500 Hz IMU + 50 MP OIS Camera",
                   body="HIGH_SAMPLING_RATE_SENSORS verifies every vibration pulse in closed loop and tracks 0.1–5 Hz Romberg sway; OIS stabilizes plantar imaging.",
                   pill=("Sensors", INDIGO, INDIGO_SOFT, RGBColor(0xC7, 0xD2, 0xFE)), body_size=9.1)
    add_card_block(s, 7.14, 5.10, 5.50, 0.98, title="Multi-OEM Physical Audit (4 Real Phones)",
                   body="Tested on OnePlus CPH2569, realme RMX3990, vivo V2318 & Nothing (3a). 5-Path Haptic HAL Probe catches compressed or lying amp=false HALs via IMU FFT.",
                   fill=DARK, border=DARK_BORDER, title_color=WHITE, body_color=DARK_MUTED,
                   pill=("Verified", EMERALD, EMERALD_SOFT, None), body_size=9.0)
    add_note_strip(s, 6.42, "Flagship Readiness: Android 10–16 (API 29–36), arm64-v8a. Capabilities & FOAM maps are queried dynamically on launch — never hard-coded to one device.")

    # ---- SLIDE 5: CLOSED-LOOP LRA-IMU CALIBRATION ----
    s = prs.slides.add_slide(blank)
    add_chrome(s, 5, "Cross-Phone Physics Calibration & Contact Guard",
               "Sparsh · Raw g RMS, μm & ISO dB always displayed beside provisional V-eqv* index pending OPD validation study.")
    add_heading(s, "Physics Before Guesswork · ISO 13091-1/2 & QUEST+",
                "Closed-Loop LRA–IMU Calibration & Live Skin-Damping Guard", title_size=26)
    add_kpi_strip(s, 1.62, [
        (TEAL, "100–120 Hz", "Hospital biothesiometers & FOAM target"),
        (COBALT, "128 Hz", "Clinical Rydel-Seiffer tuning fork"),
        (INDIGO, "130–230 Hz", "Smartphone native LRA resonance"),
        (EMERALD, "60–400 Hz", "Pacinian corpuscle band (invariance)"),
    ])
    add_rect(s, 0.48, 2.60, 12.37, 2.98, fill=PANEL, border=BORDER, rounded=True)
    add_card_block(s, 0.68, 2.80, 5.88, 2.58,
                   kicker="1 · 2-Second IMU Self-Calibration Curve (FFT + LUT)",
                   title="Maps Real OEM Deadzone & Delivered g_rms",
                   body="•  Raw Android amplitude sliders clamp unevenly across steps 1–30.\n•  8-step sweep logs FFT peak frequency f0, noise floor (~0.0008 g), dynamic range & deadzone.\n•  Calibrated LUT feeds Bayesian QUEST+ with measured g_delivered rather than nominal command.\n•  24-hour cache avoids repeating the 2.2s sweep on consecutive clinic visits.",
                   body_size=10.0)
    add_card_block(s, 6.76, 2.80, 5.88, 2.58,
                   kicker="2 · Live ContactGuard & Damping Rejection (r = g_meas / g_ref)",
                   title="Protects Every Pulse Against Bad Contact",
                   body="•  Optimal Light Touch (0.45× – 1.35×): Counted cleanly into the 60×5 Weibull posterior.\n•  Over-Damped (r < 0.45×): Heavy press pauses exam until touch lightens.\n•  Motion Artifact: Rejects shakes/tilts (> 0.35 rad/s) automatically.\n•  0% Silent Sham Catch Trials: Catch Honesty % flags guessing on silent cue beeps.",
                   body_size=10.0)
    add_card_block(s, 0.48, 5.74, 3.98, 1.06, kicker="01 · Stanford Anchor",
                   body="80 Hz AUC = 0.86 (100% sens, 67% spec) vs 230 Hz 0.67 (Adenekan et al., JDST 2026).", fill=PANEL, body_size=9.5)
    add_card_block(s, 4.67, 5.74, 3.98, 1.06, kicker="02 · Honest Flat-HAL Mode",
                   body="When an OEM compresses amplitude (< 1.8×), flags WARN_FLAT_ACTUATOR transparently.", fill=PANEL, body_size=9.5)
    add_card_block(s, 8.87, 5.74, 3.98, 1.06, kicker="03 · No False Negatives",
                   body="Missing ≥ 3 max-output pulses sets OVER_CEILING_ELEVATED_RISK instead of normal.", fill=PANEL, body_size=9.5)

    # ---- SLIDE 6: GOOGLE LITERT FOR GYRO & ACCEL ----
    s = prs.slides.add_slide(blank)
    add_chrome(s, 6, "Google LiteRT AI for Gyroscope & Accelerometer Accuracy",
               "Sparsh · Built-in Trace Collector exports labeled 400–500 Hz CSV IMU logs offline for Google LiteRT INT8 training.")
    add_heading(s, "Hybrid Sensor Fusion · Physics Live + Google AI Roadmap",
                "Using Google LiteRT Models to Sharpen Gyro & Accelerometer Accuracy", title_size=24.5)
    add_pill(s, 10.45, 1.04, 2.40, "Bounded AI · Zero Hallucination", fg=AMBER, bg=AMBER_SOFT, border=RGBColor(0xF3, 0xCF, 0xA0), size=7.2)

    add_rect(s, 0.48, 1.68, 12.37, 2.38, fill=PANEL, border=BORDER, rounded=True)
    add_text(s, 0.72, 1.84, 7.0, 0.22, "2-STAGE HYBRID IMU PIPELINE (400–500 Hz)", size=8.5, bold=True, color=TEAL)
    add_card_block(s, 0.72, 2.18, 2.55, 1.62, kicker="Raw MEMS Input", title="6-Axis IMU",
                   body="3-Axis Accelerometer (g)\n3-Axis Gyroscope (rad/s)\n400–500 Hz live ring buffer",
                   kicker_color=COBALT, title_size=13, body_size=9.4)
    add_card_block(s, 3.58, 2.18, 2.75, 1.62, kicker="● Stage A · Live Today", title="Deterministic DSP",
                   body="5-sample spike filter + FFT\nMadgwick AHRS quaternion\n3D tangent-basis Romberg",
                   fill=EMERALD_SOFT, border=EMERALD, kicker_color=EMERALD, body_color=RGBColor(0x06, 0x5F, 0x46), title_size=13, body_size=9.4)
    add_card_block(s, 6.64, 2.12, 3.12, 1.74, kicker="Stage B · Google LiteRT Roadmap", title="INT8 1D-CNN / TCN",
                   body="• Gyro thermal bias residual\n• Tremor vs 0.1–5 Hz sway gate\n• Hexagon HTP / Adreno / XNNPACK",
                   fill=AMBER_SOFT, border=AMBER, kicker_color=AMBER, body_color=AMBER_TEXT, title_size=13, body_size=9.4)
    add_card_block(s, 10.07, 2.18, 2.55, 1.62, kicker="Verified Physics Output", title="Clinical Engines",
                   body="QUEST+ (g_delivered)\nContactGuard damping ratio\n95% Ellipse · Romberg Ratio",
                   fill=DARK, border=DARK_BORDER, kicker_color=MINT, title_color=WHITE, body_color=DARK_MUTED, title_size=13, body_size=9.4)
    for ax in (3.30, 6.36, 9.79):
        arr = s.shapes.add_shape(MSO_SHAPE.RIGHT_ARROW, Inches(ax), Inches(2.90), Inches(0.25), Inches(0.18))
        arr.fill.solid(); arr.fill.fore_color.rgb = TEAL; arr.line.fill.background()

    add_card_block(s, 0.48, 4.24, 3.98, 1.98, title="1 · Gyro Bias Drift Model",
                   body="Consumer MEMS gyros drift thermally during 15s Eyes-Closed holds. A compact LiteRT INT8 regressor predicts clamped bias residuals (±0.05 rad/s) to keep EO/EC sway ellipses honest.",
                   pill=("Roadmap", AMBER, AMBER_SOFT, RGBColor(0xF3, 0xCF, 0xA0)), body_size=9.8)
    add_card_block(s, 4.67, 4.24, 3.98, 1.98, title="2 · Accel Noise & Tremor Gate",
                   body="Separates true postural sway (0.1–5 Hz) from clothing rustle, breaths & micro-tremor, while isolating 60–250 Hz LRA vibration energy from ambient floor rumble.",
                   pill=("Roadmap", AMBER, AMBER_SOFT, RGBColor(0xF3, 0xCF, 0xA0)), body_size=9.8)
    add_card_block(s, 8.87, 4.24, 3.98, 1.98, title="3 · Contact-Artifact Classifier",
                   body="Rule-based ContactGuard runs live today; a LiteRT waveform classifier trained on real Trace Collector (SCR-09) CSVs extends accuracy across skin & floor surfaces.",
                   pill=("Rule Live", EMERALD, EMERALD_SOFT, RGBColor(0xB7, 0xE4, 0xCE)), body_size=9.8)

    add_note_strip(s, 6.40, "Technical Honesty: Madgwick AHRS, 3D tangent-basis Romberg (UT-RB-10 60°-tilted test), and ContactGuard pass unit tests today. No synthetic ML accuracy figures are claimed before real-trace validation.", amber=True)

    # ---- SLIDE 7: PLANTAR VISION ----
    s = prs.slides.add_slide(blank)
    add_chrome(s, 7, "Plantar Vision & OpenGL ES 3.2 Relative Optical Perfusion",
               "Sparsh · CAMERA permission isolated on feat/plantar-vision-original-prd; Core main branch stays strictly camera-free.")
    add_heading(s, "IWGDF Visual Sole Companion · Adreno GPU Shaders",
                "Plantar Perfusion Mapping & Wound Segmentation Cascade", title_size=25.5)
    add_pill(s, 9.72, 1.04, 3.13, "Branch: feat/plantar-vision-original-prd", fg=COBALT, bg=COBALT_SOFT, border=RGBColor(0xBF, 0xDB, 0xFE), size=7.0)
    add_rect(s, 0.48, 1.66, 12.37, 4.62, fill=PANEL, border=BORDER, rounded=True)
    add_picture_cover(s, ASSETS / "plantar_perfusion.jpg", 0.68, 1.86, 6.26, 4.22)
    add_card_block(s, 7.14, 1.86, 5.50, 1.24,
                   kicker="Camera2 Acquisition · Zero-Copy GLES 3.2",
                   title="Flash-On − Flash-Off Burst & Upright ROI",
                   body="Matched by CaptureRequest tag & SENSOR_TIMESTAMP (with single-frame fallback & SENSOR_ORIENTATION rotation). Fragment shader samples SurfaceTexture directly on GPU.",
                   body_size=9.5)
    add_card_block(s, 7.14, 3.22, 5.50, 1.18,
                   kicker="In-Place Capture Review",
                   title="Side-by-Side Perfusion Δ + Raw ROI",
                   body="Review log(R/G) baseline-normalized map (red = higher Δ, blue = lower Δ), Palm Blanching Demo, Retake without restarting EGL, and optional 27 mm ₹10 coin scale.",
                   body_size=9.5)
    add_card_block(s, 7.14, 4.52, 5.50, 1.14,
                   title="YOLOv11n-seg Wound Cascade (LiteRT)",
                   body="Pure-Kotlin decoder, NMS, 160×160 mask union & NPU → GPU → CPU_XNNPACK cascade wired & unit-tested (RP-HIL-06). Offline script targets FUSeg + AZH datasets.",
                   fill=AMBER_SOFT, border=RGBColor(0xF3, 0xCF, 0xA0), body_color=AMBER_TEXT,
                   pill=("Weights Next", AMBER, AMBER_SOFT, RGBColor(0xF3, 0xCF, 0xA0)), body_size=9.1)
    add_rect(s, 7.14, 5.76, 5.50, 0.34, fill=AMBER_SOFT, border=RGBColor(0xF3, 0xCF, 0xA0), rounded=True)
    add_text(s, 7.28, 5.81, 5.25, 0.24, "Honest Label: Relative Optical Perfusion Index — NOT °C, NOT SpO2 / StO2.", size=8.4, bold=True, color=AMBER_TEXT, valign=MSO_ANCHOR.MIDDLE)
    add_note_strip(s, 6.42, "Why paired with nerve testing: A patient with silent neuropathy can develop an unnoticed plantar sore — visual inspection catches risk early alongside vibration testing.")

    # ---- SLIDE 8: ARCHITECTURE & GEMMA 3n ----
    s = prs.slides.add_slide(blank)
    add_chrome(s, 8, "Systems Architecture & Google Gemma 3n E2B Offline Co-Pilot",
               "Sparsh · Pure Kotlin + Compose + OpenGL ES 3.2 + Google LiteRT / LiteRT-LM (zero native C++ build overhead).")
    add_heading(s, "Deterministic DSP Core Isolated From Generative AI",
                "Pure Kotlin Architecture + Gemma 3n Behind a Hard Memory Barrier", title_size=24.5)
    add_rect(s, 0.48, 1.66, 12.37, 4.62, fill=PANEL, border=BORDER, rounded=True)

    add_card_block(s, 0.68, 1.88, 2.40, 1.48, kicker="Tier 01 · Input HAL", title="Sensors & Camera2",
                   body="5-path LRA probe, 400–500 Hz IMU ring, earphone-only masking, Camera2 YUV burst & Replay HAL.", body_size=9.0)
    add_card_block(s, 3.22, 1.88, 2.40, 1.48, kicker="Tier 02 · Pure DSP", title="Deterministic Core",
                   body="Radix-2 FFT, QUEST+, ContactGuard, 3D Romberg, GLES 3.2 perfusion & ClinicalFusion firewall.",
                   fill=TEAL_SOFT, border=RGBColor(0xB4, 0xE2, 0xDA), body_size=9.0)
    add_card_block(s, 5.76, 1.88, 2.40, 1.48, kicker="Tier 03 · Edge AI", title="Gemma 3n + Vault",
                   body="Optional LiteRT-LM INT4 co-pilot, Room SQLite, offline TTS, 20s RAM PTT & signed PDF/QR.",
                   fill=DARK, border=DARK_BORDER, kicker_color=MINT, title_color=WHITE, body_color=DARK_MUTED, body_size=9.0)

    add_rect(s, 0.68, 3.50, 7.48, 1.46, fill=WHITE, border=BORDER, rounded=True)
    add_text(s, 0.88, 3.62, 6.2, 0.22, "EXAMLIFECYCLEMANAGER · 2-PHASE HARD MEMORY BARRIER", size=8.4, bold=True, color=TEAL)
    add_card_block(s, 0.88, 3.92, 2.16, 0.86, kicker="Phase A · Sensing", body="IMU · LRA · Camera2 · GLES",
                   fill=EMERALD_SOFT, border=EMERALD, kicker_color=EMERALD, body_color=RGBColor(0x06, 0x5F, 0x46), body_size=8.9)
    add_card_block(s, 3.32, 3.88, 2.20, 0.94, kicker="BARRIER_CLEAN", body="All hardware closed + GC\n0 concurrent RAM",
                   fill=AMBER_SOFT, border=AMBER, kicker_color=AMBER, body_color=AMBER_TEXT, body_size=8.5)
    add_card_block(s, 5.80, 3.92, 2.16, 0.86, kicker="Phase B · Co-Pilot", body="Gemma 3n on mlExecutor",
                   fill=INDIGO_SOFT, border=INDIGO, kicker_color=INDIGO, body_color=RGBColor(0x31, 0x2E, 0x81), body_size=8.9)
    for ax in (3.06, 5.54):
        arr = s.shapes.add_shape(MSO_SHAPE.RIGHT_ARROW, Inches(ax), Inches(4.26), Inches(0.24), Inches(0.16))
        arr.fill.solid(); arr.fill.fore_color.rgb = TEAL; arr.line.fill.background()

    add_card_block(s, 0.68, 5.10, 2.40, 0.98, kicker="Numeric Lock",
                   body="LLM never computes or modifies V-eqv*, Romberg, IDRS, or IWGDF Tier.", fill=WHITE, body_size=8.9)
    add_card_block(s, 3.22, 5.10, 2.40, 0.98, kicker="Bilingual + Safe",
                   body="CarePlanValidator blocks diagnosis/drug claims; EN/HI templates run offline.", fill=WHITE, body_size=8.9)
    add_card_block(s, 5.76, 5.10, 2.40, 0.98, kicker="Compact APK",
                   body="Gemma 3n (~1.5 GB) sideloads optionally; release APK stays 26 MB.", fill=WHITE, body_size=8.9)

    add_picture_cover(s, ASSETS / "gemma_silicon.jpg", 8.36, 1.88, 4.28, 4.20)
    add_note_strip(s, 6.42, "Architecture Guarantee: verifyCoreDspPurity proves zero Android imports inside :core-dsp. Zero cloud APIs, zero backups (allowBackup=false), DPDP Act 2023 ready.")

    # ---- SLIDE 9: TRENDS & PDF ----
    s = prs.slides.add_slide(blank)
    add_chrome(s, 9, "Longitudinal Trends & 1-Tap Bilingual A4 Doctor PDF",
               "Sparsh · Sample · Ramesh shown above carries an explicit SAMPLE HISTORY watermark on exported PDFs.")
    add_heading(s, "Clinical Output · 6-Month Sensitivity Trend & Offline FHIR R4 QR",
                "Actionable Longitudinal Trends — Not Throwaway Numbers", title_size=25)
    add_pill(s, 9.25, 1.04, 1.12, "<15 V* Normal", fg=EMERALD, bg=EMERALD_SOFT, border=RGBColor(0xB7, 0xE4, 0xCE), size=6.8)
    add_pill(s, 10.45, 1.04, 1.22, "15–25 V* Monitor", fg=AMBER, bg=AMBER_SOFT, border=RGBColor(0xF3, 0xCF, 0xA0), size=6.8)
    add_pill(s, 11.75, 1.04, 1.10, ">25 V* Review", fg=CORAL, bg=CORAL_SOFT, border=RGBColor(0xFB, 0xCF, 0xE8), size=6.8)

    add_rect(s, 0.48, 1.66, 12.37, 4.62, fill=PANEL, border=BORDER, rounded=True)
    add_phone_mockup(s, ASSETS / "ui_pdf_preview.png", 0.86, 1.92, 1.92, 3.84, caption="Actual A4 PDF Preview")
    add_phone_mockup(s, ASSETS / "ui_trends.png", 3.16, 1.92, 1.92, 3.84, caption="Actual 6-Month Trend UI")

    add_card_block(s, 5.56, 1.96, 7.04, 1.24,
                   kicker="01 · Early Drift Detection",
                   title="Flags Subtle Decline Before Ulcers",
                   body="Plotting monthly visits with 95% credible intervals flags upward shifts (e.g., 10.8 V* → 14.2 V*, PROGRESSIVE_DRIFT) so clinicians intervene early with protective footwear and glycemic review.",
                   body_size=9.8)
    add_card_block(s, 5.56, 3.34, 7.04, 1.24,
                   kicker="02 · Cryptographic Clinician Handoff",
                   title="SHA-256 Stamped A4 PDF + FHIR R4 QR",
                   body="Every vector A4 PDF packs the 3-ring snapshot, raw g RMS / μm / dB, Romberg ellipse (±5°), MDRF IDRS, DNS flags, SHA-256 digest & zlib+Base45 offline FHIR R4 QR (≤ 2,369 chars).",
                   body_size=9.8)
    add_card_block(s, 5.56, 4.72, 7.04, 1.24,
                   kicker="03 · Bilingual Patient Adherence",
                   title="English & Hindi Daily Care Plan",
                   body="Plain-language care steps (plantar mirror check, wide-toe footwear, monthly re-test) with offline TTS read-aloud — ready to print or share via WhatsApp directly on tap.",
                   fill=TEAL_SOFT, border=RGBColor(0xB4, 0xE2, 0xDA), body_size=9.8)
    add_note_strip(s, 6.42, "Payload Integrity: QrEncoderAndFirewallTest verifies canonical JSON round-trip and SHA-256 checksum match across every offline FHIR R4 bundle.")

    # ---- SLIDE 10: 12-FEATURE MATRIX ----
    s = prs.slides.add_slide(blank)
    add_chrome(s, 10, "Complete Application Features List (Synced With In-App Guide)",
               "Sparsh · Exact same 12-item feature list ships inside the app's Guide tab with interactive All / Live / Roadmap filters.")
    add_heading(s, "Interactive Filter Inside App · All (12) · Live (9) · Roadmap (3)",
                "Complete Feature Inventory — Live Today vs. AI Roadmap", title_size=25.5)
    add_pill(s, 9.55, 1.04, 1.48, "9 Live & Compiled", fg=EMERALD, bg=EMERALD_SOFT, border=RGBColor(0xB7, 0xE4, 0xCE), size=7.0)
    add_pill(s, 11.12, 1.04, 1.73, "3 AI / HW Roadmap", fg=AMBER, bg=AMBER_SOFT, border=RGBColor(0xF3, 0xCF, 0xA0), size=7.0)

    add_rect(s, 0.48, 1.66, 12.37, 4.62, fill=PANEL, border=BORDER, rounded=True)
    features = [
        ("1. Closed-Loop LRA–IMU Cal", "2.2s sweep measures delivered g RMS, FFT resonant f0, deadzones & dynamic range ratio.", False, "Live"),
        ("2. Bayesian QUEST+ Engine", "300-cell Weibull posterior updated with actual IMU-measured g_delivered + 95% CI.", False, "Live"),
        ("3. ContactGuard & 0% Sham", "Pauses over-damping & shakes; hidden silent sham pulses report Catch Honesty %.", False, "Live"),
        ("4. 3D Tangent-Basis Romberg", "400–500 Hz gyro + accel Madgwick AHRS, EO/EC ratio & orientation-invariant sway ellipse.", False, "Live"),
        ("5. Plantar Vision & GLES 3.2", "Camera2 Flash-On/Off pair, upright ROI, relative Δ map & in-place Capture Review overlay.", False, "Live*"),
        ("6. Gemma 3n E2B Co-Pilot", "Google LiteRT-LM bilingual EN/HI plain-language care plan, RAM PTT audio & offline TTS.", False, "Live*"),
        ("7. MDRF IDRS & IWGDF Firewall", "Deterministic tiers with DNS symptom override & OVER_CEILING elevated-risk flag.", False, "Live"),
        ("8. A4 Doctor PDF & FHIR QR", "1-tap vector PDF, SHA-256 checksum, offline FHIR R4 QR & 6-month trend sparkline.", False, "Live"),
        ("9. 0-Byte Vault & Silicon HUD", "INTERNET stripped, Room SQLite, 5-path haptic probe & floating HackMatrix overlay.", False, "Live"),
        ("10. LiteRT Neural IMU Denoiser", "INT8 1D-CNN/TCN suppresses gyro drift, tremor & floor bias before AHRS/QUEST+ fusion.", True, "Roadmap"),
        ("11. YOLOv11n-seg Weights", "FUSeg+AZH INT8 weights plugged into existing NPU→GPU→CPU cascade & ₹10 coin scaler.", True, "Roadmap"),
        ("12. iQOO 16 FOAM & OPD Study", "091640 X+Z LRA + Android 16 100–120 Hz envelopes + multi-site biothesiometer study.", True, "Roadmap"),
    ]
    cw, ch, gx, gy = 3.92, 0.98, 0.14, 0.11
    for i, (ft, fd, is_rm, st) in enumerate(features):
        r, c = divmod(i, 3)
        fx = 0.66 + c * (cw + gx)
        fy = 1.84 + r * (ch + gy)
        add_card_block(
            s, fx, fy, cw, ch, title=ft, body=fd,
            fill=AMBER_SOFT if is_rm else WHITE,
            border=RGBColor(0xF3, 0xCF, 0xA0) if is_rm else BORDER,
            body_color=AMBER_TEXT if is_rm else INK2,
            title_size=10.6, body_size=8.6,
            pill=(st, AMBER if is_rm else EMERALD, AMBER_SOFT if is_rm else EMERALD_SOFT,
                  RGBColor(0xF3, 0xCF, 0xA0) if is_rm else RGBColor(0xB7, 0xE4, 0xCE)),
        )
    add_note_strip(s, 6.42, "*Plantar Vision is active on feat/plantar-vision-original-prd (main Core branch stays camera-free). Gemma 3n activates with optional INT4 .litertlm sidecar; EN/HI templates run otherwise.")

    # ---- SLIDE 11: 30s STAGE DEMO ----
    s = prs.slides.add_slide(blank)
    add_chrome(s, 11, "Unbreakable 30-Second Live Stage Demo & Verification Proof",
               "Sparsh · Engineering discipline modelled on IEC 62304 / ISO 14971 / IEEE 29148 — screening prototype, not a certified device.")
    add_heading(s, "Immune to Hall Noise, Stage Lighting & Dead Wi-Fi",
                "Built to Never Fail on Stage: 30-Second Tactile Judge Protocol", title_size=25)
    add_rect(s, 0.48, 1.66, 12.37, 4.18, fill=PANEL, border=BORDER, rounded=True)
    steps = [
        ("0:00 – 0:15 · Step 01", TEAL, TEAL_SOFT, "Fingertip Demo Mode",
         "Hand the phone directly to a judge. Touching one bottom corner lightly against their fingertip runs an isolated 30s adaptive QUEST+ sweep — never polluting Hallux foot-risk records.",
         "Zero Audio Dependency: Pure tactile LRA + IMU loop works cleanly in noisy auditoriums.", False),
        ("0:15 – 0:22 · Step 02", COBALT, COBALT_SOFT, "Live 0% Sham Catch",
         "Sparsh silently injects zero-vibration control pulses mid-sequence with the same cue beep. Answering honestly flashes “0% Sham Verified”; guessing drops Catch Honesty & flags retest.",
         "Zero Lighting Dependency: Core nerve & Romberg sway need no camera framing on stage.", False),
        ("0:22 – 0:30 · Step 03", EMERALD, EMERALD_SOFT, "Airplane Mode HUD",
         "Tap ⚡ HUD or toggle the floating HackMatrix overlay in Airplane Mode to prove live UI FPS, P95 ms, PSS RAM, thermal headroom, 400–500 Hz IMU rate & 0 B TX / 0 B RX egress.",
         "Zero Network Dependency: Verified offline under Airplane Mode + stripped APK permissions.", True),
    ]
    for i, (tag, fg, bg, st, sb, sfoot, is_dark) in enumerate(steps):
        sx = 0.72 + i * 3.22
        add_rect(s, sx, 1.92, 3.04, 3.66, fill=DARK if is_dark else WHITE,
                 border=DARK_BORDER if is_dark else BORDER, rounded=True)
        add_pill(s, sx + 0.18, 2.12, 1.72, tag, fg=fg, bg=bg, size=7.2)
        add_text(s, sx + 0.18, 2.52, 2.68, 0.36, st, size=14.2, bold=True, color=WHITE if is_dark else INK)
        add_text(s, sx + 0.18, 2.94, 2.68, 1.56, sb, size=9.8, color=DARK_MUTED if is_dark else INK2, line_spacing=1.28)
        fbox = add_rect(s, sx + 0.18, 4.72, 2.68, 0.66,
                        fill=RGBColor(0x16, 0x22, 0x35) if is_dark else PANEL,
                        border=RGBColor(0x2B, 0x3A, 0x52) if is_dark else BORDER, rounded=True)
        add_text(s, sx + 0.28, 4.78, 2.48, 0.54, sfoot, size=8.4,
                 color=DARK_MUTED if is_dark else INK2, valign=MSO_ANCHOR.MIDDLE)
    add_phone_mockup(s, ASSETS / "ui_results.png", 10.62, 1.92, 1.76, 3.52, caption="Live 3-Ring Output")
    add_kpi_strip(s, 6.02, [
        (EMERALD, "64 / 64", "Unit & DSP tests passing (0 fail, 0 err)"),
        (COBALT, "26 MB", "R8 minified arm64-v8a release APK"),
        (INDIGO, "4 OEMs", "OnePlus · realme · vivo · Nothing tested"),
        (TEAL, "CSV Replay", "Deterministic fallback HAL for judges"),
    ])

    # ---- SLIDE 12: SCALE ROADMAP & RUBRIC ----
    s = prs.slides.add_slide(blank)
    add_chrome(s, 12, "India Scale, Validation Roadmap & 100-Point Rubric",
               "github.com/iQOO-Builder-Cup/SparshAI · Thank you · Screening & trend tool, not a clinical diagnosis.")
    add_heading(s, "From Living Rooms to Rural Clinics at ₹0 Extra Hardware",
                "Rollout Roadmap & iQOO Builders Cup Scorecard", title_size=26)
    add_pill(s, 10.62, 1.04, 2.23, "100 / 100 Rubric Coverage", fg=EMERALD, bg=EMERALD_SOFT, border=RGBColor(0xB7, 0xE4, 0xCE))

    add_card_block(s, 0.48, 1.62, 3.98, 1.12, kicker="01 · Households (B2C)", title="Home Family Care",
                   body="Free 90s core exam & PDF; multi-profile 6-month longitudinal drift tracking for aging diabetic parents — EN/HI voice-guided.", body_size=9.1)
    add_card_block(s, 4.67, 1.62, 3.98, 1.12, kicker="02 · Primary Care (B2G)", title="ASHA & Rural Clinics",
                   body="100% offline Room SQLite queues & ABDM-ready FHIR R4 QR handover turn one phone into a portable screening kiosk.", body_size=9.1)
    add_card_block(s, 8.87, 1.62, 3.98, 1.12, kicker="03 · Hospital OPD (B2B)", title="Diabetology Pre-Triage",
                   body="Waiting-room screening flags elevated thresholds (>25 V*) & DNS symptoms with printable A4 summaries for specialists.", body_size=9.1)

    add_rect(s, 0.48, 2.86, 12.37, 1.16, fill=PANEL, border=BORDER, rounded=True)
    add_text(s, 0.68, 2.95, 7.0, 0.20, "3-PHASE CLINICAL VALIDATION & ROLLOUT  (NOW → 90 DAYS → SCALE)", size=8.0, bold=True, color=TEAL)
    add_card_block(s, 0.68, 3.18, 3.88, 0.72, kicker="Phase 01 · Now", title="Hackathon MVP",
                   body="Pure-Kotlin LRA/IMU, QUEST+, Romberg, GLES 3.2 plantar & PDF.", title_size=10.0, body_size=8.3)
    add_card_block(s, 4.72, 3.18, 3.88, 0.72, kicker="Phase 02 · Next 90 Days", title="OPD Study + ML Training",
                   body="Paired study vs 100 Hz biothesiometer; LiteRT IMU & YOLO weights.", title_size=10.0, body_size=8.3)
    add_card_block(s, 8.76, 3.18, 3.88, 0.72, kicker="Phase 03 · Scale", title="Primary-Care Deployment",
                   body="Vernacular rollout across Tier-2/3 clinics, ASHA cohorts & families.", title_size=10.0, body_size=8.3)

    # Native editable rubric table
    rows = [
        ("Technical Merit & Feasibility (Tie-Breaker)", "35", "Pure-Kotlin DSP (64/64 tests green), 2-Phase Memory Barrier, 5-path haptic probe, upright Flash-On/Off Camera2 burst & Trace-Collector-backed LiteRT IMU roadmap."),
        ("Innovation", "20", "First offline Android bundle uniting closed-loop LRA–IMU calibration, QUEST+ w/ 0% sham honesty, 3D Romberg, GLES 3.2 relative perfusion Δ & Gemma 3n E2B."),
        ("Business Viability", "20", "237M+ Indian adult reach at ₹0 extra hardware capex, ABDM-ready offline FHIR R4 QR, Hindi/English UX & clear B2C / Clinic / Public Health models."),
        ("Phone Readiness", "15", "Purpose-built for iQOO 16 (091640 X+Z LRA, 400–500 Hz IMU, Adreno GLES 3.2, Hexagon NPU) with graceful HAL adaptation verified across 4 real OEMs."),
        ("Presentation & Demo", "10", "30s Fingertip Stage Demo, live floating HackMatrix HUD (0 B TX), real shipped Android UI screenshots, 12-item in-app feature list & 1-tap A4 PDF."),
    ]
    tbl_shape = s.shapes.add_table(len(rows) + 1, 3, Inches(0.48), Inches(4.16), Inches(12.37), Inches(2.68))
    tbl = tbl_shape.table
    tbl.columns[0].width = Inches(3.25)
    tbl.columns[1].width = Inches(0.85)
    tbl.columns[2].width = Inches(8.27)
    headers = ["JUDGING CRITERION", "PTS", "VERIFIABLE PROOF INSIDE SPARSH 2.0"]
    for c_idx, h_txt in enumerate(headers):
        cell = tbl.cell(0, c_idx)
        cell.fill.solid(); cell.fill.fore_color.rgb = PANEL
        p = cell.text_frame.paragraphs[0]
        p.alignment = PP_ALIGN.CENTER if c_idx == 1 else PP_ALIGN.LEFT
        r = p.add_run(); r.text = h_txt; r.font.name = FONT; r.font.size = Pt(8.5); r.font.bold = True; r.font.color.rgb = TEAL
    for r_idx, (crit, pts, proof) in enumerate(rows, start=1):
        for c_idx, val in enumerate((crit, pts, proof)):
            cell = tbl.cell(r_idx, c_idx)
            cell.fill.solid(); cell.fill.fore_color.rgb = WHITE
            cell.vertical_anchor = MSO_ANCHOR.MIDDLE
            p = cell.text_frame.paragraphs[0]
            p.alignment = PP_ALIGN.CENTER if c_idx == 1 else PP_ALIGN.LEFT
            r = p.add_run(); r.text = val; r.font.name = FONT
            r.font.size = Pt(11.5 if c_idx == 1 else 9.2)
            r.font.bold = c_idx in (0, 1)
            r.font.color.rgb = TEAL if c_idx == 1 else (INK if c_idx == 0 else INK2)

    prs.save(str(OUT_PPTX))
    print(f"Saved {OUT_PPTX} ({OUT_PPTX.stat().st_size:,} bytes, {len(prs.slides)} slides)")


if __name__ == "__main__":
    build()
