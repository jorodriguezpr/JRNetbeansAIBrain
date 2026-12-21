"""Builds a blank, fillable test form (fictional clinic, no real data) with every kind of PDF control."""
import sys
from reportlab.lib.pagesizes import letter
from reportlab.lib import colors
from reportlab.pdfgen import canvas
from pypdf import PdfReader, PdfWriter
from pypdf.generic import (ArrayObject, DictionaryObject, FloatObject, NameObject, NumberObject,
                           TextStringObject)

out = sys.argv[1]
tmp = out + '.tmp.pdf'
W, H = letter
M = 50
c = canvas.Canvas(tmp, pagesize=letter)
c.setTitle('New Patient Registration (test form)')
form = c.acroForm
BORDER = colors.HexColor('#888888')
FILL = colors.HexColor('#F3F6FB')


def header(title, sub):
    c.setFont('Helvetica-Bold', 16)
    c.drawString(M, H - 50, title)
    c.setFont('Helvetica', 9)
    c.drawString(M, H - 64, sub)


def section(y, text):
    c.setFillColor(colors.HexColor('#1F3A5F'))
    c.rect(M, y - 4, W - 2 * M, 16, fill=1, stroke=0)
    c.setFillColor(colors.white)
    c.setFont('Helvetica-Bold', 10)
    c.drawString(M + 6, y, text)
    c.setFillColor(colors.black)
    return y - 26


def label(x, y, text, size=8):
    c.setFont('Helvetica', size)
    c.drawString(x, y, text)


def text(name, x, y, w, lab, tip=None, h=16, multi=False, maxlen=None):
    label(x, y + h + 2, lab)
    kw = dict(name=name, x=x, y=y, width=w, height=h, borderColor=BORDER, fillColor=FILL,
              borderWidth=0.5, fontSize=9, forceBorder=True)
    if tip:
        kw['tooltip'] = tip
    flags = (['multiline'] if multi else []) + (['required'] if lab.endswith('*') else [])
    kw['fieldFlags'] = ' '.join(flags)
    if maxlen:
        kw['maxlen'] = maxlen
    form.textfield(**kw)


def check(name, x, y, lab, tip=None):
    kw = dict(name=name, x=x, y=y, size=11, buttonStyle='check', borderColor=BORDER, fillColor=FILL,
              borderWidth=0.5, forceBorder=True, fieldFlags='required' if lab.endswith('*') else '')
    if tip:
        kw['tooltip'] = tip
    form.checkbox(**kw)
    label(x + 15, y + 2, lab, 9)


def radios(name, x, y, question, options, gap=95):
    label(x, y + 16, question)
    for i, opt in enumerate(options):
        form.radio(name=name, value=opt.replace(' ', '_'), x=x + i * gap, y=y, size=11, buttonStyle='circle',
                   borderColor=BORDER, fillColor=FILL, borderWidth=0.5, forceBorder=True, selected=False,
                   fieldFlags='noToggleToOff radio' + (' required' if question.endswith('*') else ''))
        label(x + i * gap + 15, y + 2, opt, 9)


def combo(name, x, y, w, lab, options, tip=None):
    label(x, y + 18, lab)
    kw = dict(name=name, x=x, y=y, width=w, height=16, options=[' '] + options, value=' ',
              borderColor=BORDER, fillColor=FILL, borderWidth=0.5, fontSize=9, forceBorder=True)
    if tip:
        kw['tooltip'] = tip
    form.choice(**kw)


# ---------------------------------------------------------------- page 1
header('Sunny Valley Community Clinic - New Patient Registration',
       'TEST FORM - fictional clinic. Fields marked * are required. Please print clearly.')
y = H - 95
y = section(y, '1. PATIENT INFORMATION')
y -= 14
text('first_name', M, y, 180, 'First name *', tip='Patient first name')
text('middle_initial', M + 190, y, 40, 'M.I.', maxlen=1)
text('last_name', M + 240, y, 200, 'Last name *', tip='Patient last name')
text('dob', M + 450, y, 62, 'Date of birth *', tip='Date of birth (MM/DD/YYYY)')
y -= 46
radios('sex', M, y, 'Sex *', ['Female', 'Male', 'Other', 'Prefer not to say'], gap=80)
combo('marital_status', M + 340, y - 3, 172, 'Marital status',
      ['Single', 'Married', 'Divorced', 'Widowed', 'Separated'])
y -= 46
text('address', M, y, 512, 'Street address')
y -= 40
text('city', M, y, 220, 'City')
combo('state', M + 230, y, 120, 'State', ['Arizona', 'California', 'Florida', 'New York', 'Puerto Rico', 'Texas'])
text('zip', M + 360, y, 80, 'ZIP code', maxlen=10)
y -= 40
text('phone', M, y, 160, 'Phone *', tip='Main phone number')
text('email', M + 170, y, 342, 'Email')
y -= 44
radios('contact_method', M, y, 'Preferred contact method', ['Phone call', 'Text message', 'Email'], gap=110)
y -= 30
label(M, y + 8, 'Preferred language (select one)')
form.listbox(name='language', x=M + 150, y=y - 30, width=140, height=46, options=['English', 'Spanish', 'Portuguese', 'Other'],
             value='English', borderColor=BORDER, fillColor=FILL, borderWidth=0.5, fontSize=9, forceBorder=True,
             tooltip='Preferred language')
y -= 58

y = section(y, '2. EMERGENCY CONTACT')
y -= 14
text('emergency_name', M, y, 220, 'Full name *')
combo('emergency_relationship', M + 230, y, 130, 'Relationship', ['Spouse', 'Parent', 'Child', 'Sibling', 'Friend', 'Other'])
text('emergency_phone', M + 370, y, 142, 'Phone *')
y -= 46

y = section(y, '3. INSURANCE')
y -= 14
radios('has_insurance', M, y, 'Do you have health insurance? *', ['Yes', 'No'], gap=60)
y -= 40
text('insurance_company', M, y, 200, 'If yes, insurance company')
text('member_id', M + 210, y, 150, 'Member ID')
text('group_number', M + 370, y, 142, 'Group number')
y -= 44
radios('policy_holder', M, y, 'Policy holder', ['Self', 'Spouse', 'Parent', 'Other'], gap=70)
text('policy_holder_other', M + 290, y - 3, 222, 'If other, specify')
c.setFont('Helvetica-Oblique', 7)
c.drawString(M, 30, 'Page 1 of 2 - test document, do not enter real personal information.')
c.showPage()

# ---------------------------------------------------------------- page 2
header('New Patient Registration (continued)', 'TEST FORM - fictional clinic.')
y = H - 95
y = section(y, '4. MEDICAL HISTORY')
y -= 6
label(M, y, 'Have you ever had any of these conditions? (check all that apply)', 9)
y -= 18
conds = ['Diabetes', 'High blood pressure', 'Asthma', 'Heart disease', 'Cancer', 'None of these']
for i, cond in enumerate(conds):
    check('cond_' + cond.lower().replace(' ', '_'), M + (i % 3) * 170, y - (i // 3) * 18, cond)
y -= 50
radios('has_allergies', M, y, 'Do you have any allergies to medicines? *', ['Yes', 'No'], gap=60)
y -= 50
text('allergies_detail', M, y, 512, 'If yes, list the medicines and the reaction', h=36, multi=True)
y -= 26
label(M, y, 'Current medications (leave blank if none)', 9)
y -= 6
cols = [('Medication name', 230), ('Dose', 110), ('How often', 172)]
rowh = 18
c.setStrokeColor(BORDER)
x = M
c.setFillColor(colors.HexColor('#E4E9F1'))
c.rect(M, y - rowh, 512, rowh, fill=1, stroke=1)
c.setFillColor(colors.black)
for title, w in cols:
    c.setFont('Helvetica-Bold', 8)
    c.drawString(x + 4, y - 12, title)
    x += w
y -= rowh
for r in range(1, 5):
    x = M
    for (title, w), key in zip(cols, ['name', 'dose', 'frequency']):
        form.textfield(name=f'med{r}_{key}', x=x, y=y - rowh, width=w, height=rowh, borderColor=BORDER,
                       fillColor=colors.white, borderWidth=0.5, fontSize=9, forceBorder=True,
                       tooltip=f'Medication {r} - {title.lower()}')
        x += w
    y -= rowh
y -= 34
radios('smoking', M, y, 'Tobacco use', ['Never', 'Former', 'Current'], gap=80)
combo('pain_level', M + 300, y - 3, 90, 'Pain today (0 = none, 10 = worst)', [str(i) for i in range(11)])
y -= 62
text('visit_reason', M, y, 512, 'Reason for today\'s visit *', h=40, multi=True, tip='Reason for visit')
y -= 34

y = section(y, '5. CONSENT AND SIGNATURE')
y -= 4
c.setFont('Helvetica', 8)
for line in ['I confirm the information above is correct to the best of my knowledge. I allow the clinic to use',
             'it for my care and to bill my insurance. I can ask for a copy of the privacy notice at any time.']:
    c.drawString(M, y, line)
    y -= 11
y -= 8
check('consent_treatment', M, y, 'I agree to receive treatment at this clinic *', tip='Consent to treatment')
y -= 18
check('consent_privacy', M, y, 'I received the notice of privacy practices *', tip='Privacy notice received')
y -= 18
check('consent_reminders', M, y, 'Send me appointment reminders by text message (optional)')
y -= 40
label(M, y + 30, 'Patient signature *')
SIG = (M, y, M + 280, y + 26)
c.setStrokeColor(BORDER)
c.line(M, y, M + 280, y)
text('signature_date', M + 300, y, 100, 'Date *', tip='Date signed')
text('printed_name', M + 410, y, 102, 'Printed name')
y -= 38

# printed-only part (no fields): blank lines and [ ] boxes, like a paper form
y = section(y, 'OFFICE USE ONLY')
y -= 6
c.setFont('Helvetica', 9)
c.drawString(M, y, 'Reviewed by: ______________________     Date: ____________     Chart #: ____________')
y -= 18
c.drawString(M, y, '[ ] ID verified      [ ] Insurance card copied      [ ] Entered in system')
c.setFont('Helvetica-Oblique', 7)
c.drawString(M, 30, 'Page 2 of 2 - test document, do not enter real personal information.')
c.showPage()
c.save()

# ---------------------------------------------------------------- signature field (reportlab has none)
reader = PdfReader(tmp)
writer = PdfWriter()
writer.append(reader)
page = writer.pages[1]
sig = DictionaryObject({
    NameObject('/Type'): NameObject('/Annot'),
    NameObject('/Subtype'): NameObject('/Widget'),
    NameObject('/FT'): NameObject('/Sig'),
    NameObject('/T'): TextStringObject('patient_signature'),
    NameObject('/TU'): TextStringObject('Patient signature'),
    NameObject('/Rect'): ArrayObject([FloatObject(v) for v in SIG]),
    NameObject('/F'): NumberObject(4),
    NameObject('/P'): page.indirect_reference,
})
ref = writer._add_object(sig)
page[NameObject('/Annots')].append(ref)
writer._root_object['/AcroForm']['/Fields'].append(ref)
writer.write(out)
import os
os.remove(tmp)

r = PdfReader(out)
fields = r.get_fields()
kinds = {}
for name, f in fields.items():
    kinds.setdefault(str(f.get('/FT')), []).append(name)
print(out, 'pages', len(r.pages), 'fields', len(fields))
for k, v in kinds.items():
    print(' ', k, len(v), ', '.join(v[:8]) + (' ...' if len(v) > 8 else ''))
