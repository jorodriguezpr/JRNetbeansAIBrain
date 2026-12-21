"""Builds a blank Word test form (fictional clinic, no real data) with styled headings, a shaded table,
check boxes, blank lines, a numbered list and a header logo. Usage: python make_test_docx.py out.docx"""
import io
import sys

from docx import Document
from docx.enum.table import WD_TABLE_ALIGNMENT
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Pt, RGBColor, Inches
from PIL import Image, ImageDraw

out = sys.argv[1]
NAVY = RGBColor(0x1F, 0x3A, 0x5F)
doc = Document()
sec = doc.sections[0]
sec.left_margin = sec.right_margin = Inches(0.8)
sec.top_margin = Inches(0.9)

normal = doc.styles['Normal']
normal.font.name = 'Arial'
normal.font.size = Pt(10)
for name in ('Heading 1', 'Heading 2'):
    st = doc.styles[name]
    st.font.name = 'Arial'
    st.font.color.rgb = NAVY
    st.font.size = Pt(16 if name == 'Heading 1' else 12)

# header with a small logo (drawn here, fictional)
img = Image.new('RGB', (240, 60), (255, 255, 255))
d = ImageDraw.Draw(img)
d.ellipse((6, 6, 54, 54), fill=(31, 58, 95))
d.rectangle((24, 18, 36, 42), fill=(255, 255, 255))
d.rectangle((18, 24, 42, 36), fill=(255, 255, 255))
d.text((66, 22), 'SUNNY VALLEY CLINIC', fill=(31, 58, 95))
buf = io.BytesIO()
img.save(buf, 'PNG')
buf.seek(0)
hp = sec.header.paragraphs[0]
hp.add_run().add_picture(buf, width=Inches(2.0))
hr = hp.add_run('\tTEST FORM - fictional clinic')
hr.font.size = Pt(8)
hr.italic = True


def shade(cell, hex_fill):
    tcPr = cell._tc.get_or_add_tcPr()
    shd = OxmlElement('w:shd')
    shd.set(qn('w:val'), 'clear')
    shd.set(qn('w:color'), 'auto')
    shd.set(qn('w:fill'), hex_fill)
    tcPr.append(shd)


def line(text):
    p = doc.add_paragraph(text)
    p.paragraph_format.space_after = Pt(6)
    return p


h = doc.add_heading('Patient Intake Form', level=1)
line('Please complete this form before your first visit. Fields marked * are required.')

doc.add_heading('1. About you', level=2)
line('Full name *: ______________________________   Date of birth *: ____________')
line('Sex: ☐ Female   ☐ Male   ☐ Other')
line('Marital status: ☐ Single   ☐ Married   ☐ Divorced   ☐ Widowed')
line('Phone *: __________________   Email: ______________________________')
line('Address: ____________________________________________________________')

doc.add_heading('2. Your health', level=2)
line('Do you smoke? ☐ Yes   ☐ No')
line('Symptoms today (check all that apply): ☐ Fever   ☐ Cough   ☐ Headache   ☐ Fatigue   ☐ Other: __________')
line('Please describe your main concern:')
line('______________________________________________________________________________')
line('______________________________________________________________________________')

doc.add_paragraph('Current medications:')
t = doc.add_table(rows=5, cols=3)
t.style = 'Table Grid'
t.alignment = WD_TABLE_ALIGNMENT.CENTER
for i, txt in enumerate(['Medication', 'Dose', 'How often']):
    c = t.rows[0].cells[i]
    c.text = ''
    r = c.paragraphs[0].add_run(txt)
    r.bold = True
    r.font.color.rgb = RGBColor(0xFF, 0xFF, 0xFF)
    shade(c, '1F3A5F')
for row in t.rows[1:]:
    for c in row.cells:
        shade(c, 'F3F6FB')
doc.add_paragraph()

doc.add_heading('3. Consent', level=2)
for txt in ['I agree to be treated at this clinic.', 'I received the notice of privacy practices.',
            'The clinic may contact me about appointments.']:
    p = doc.add_paragraph(txt, style='List Number')
line('☐ I have read and agree to the statements above *')
p = line('Signature *: ________________________________     Date *: ____________')
p.paragraph_format.space_before = Pt(12)
f = doc.add_paragraph('Thank you. Please return this form to the front desk.')
f.alignment = WD_ALIGN_PARAGRAPH.CENTER
f.runs[0].italic = True
doc.core_properties.title = 'Patient Intake Form'
doc.save(out)
print('ok', out)
