"""Compare each full-size preview page with its matching PDF page at CSS resolution."""
from pathlib import Path
import json, zipfile, xml.etree.ElementTree as ET, re
import pypdfium2 as pdfium
from PIL import Image, ImageChops, ImageStat
root = Path(__file__).resolve().parent
report = {}
for path in sorted(root.glob("*.pdf")):
    key = path.stem
    if key.startswith('edge-'): continue
    preview_key = "grid-slate" if key=="image-fallback" else key.removeprefix("fallback-")
    previews = sorted(root.glob(preview_key+"-preview-*.png"))
    pdf = pdfium.PdfDocument(path)
    spec = {"pdf_pages":len(pdf), "preview_pages":len(previews), "pages":[]}
    for i, page in enumerate(pdf):
        entry = {"pt":page.get_size()}
        text = page.get_textpage().get_text_range()
        entry["end_markers"] = re.findall(r"段末\s*(\d{2})",text)
        rows_path=root/(preview_key+'-lines.json')
        if rows_path.exists():
            rows=json.loads(rows_path.read_text(encoding='utf-8'))[i]
            pdf_lines=text.replace('\r','').split('\n')
            # Compare consecutive body lines in order, excluding inserted spaces from PDF extraction.
            cursor=0
            missing=[]
            for row in rows:
                target=''.join(row['text'].split())
                found=next((j for j in range(cursor,len(pdf_lines)) if ''.join(pdf_lines[j].split())==target),None)
                if found is None: missing.append(target)
                else: cursor=found+1
            if key == preview_key: entry['expected_body_lines']=len(rows)
            if key == preview_key: entry['unmatched_body_lines']=missing
        if i < len(previews):
            ref=Image.open(previews[i]).convert("RGB")
            img=page.render(scale=96/72).to_pil().convert("RGB").resize(ref.size)
            img.save(root/f"{key}-pdf-{i+1}.png")
            if rows_path.exists():
                # Register a text-only patch at the first, middle and last body line.
                anchors=json.loads((root/(preview_key+"-anchors.json")).read_text(encoding="utf8"))[i]
                shifts=[]
                for row in ([rows[j] for j in sorted({0,len(rows)//2,len(rows)-1})] if rows else []) + anchors:
                    x,y=round(row['left']),round(row['top'])
                    rect=(x,y,min(x+140,ref.width),min(y+17,ref.height))
                    patch=ref.crop(rect).convert('L')
                    def error(offset):
                        dx,dy=offset
                        other=img.crop((rect[0]+dx,rect[1]+dy,rect[2]+dx,rect[3]+dy)).convert('L')
                        return ImageStat.Stat(ImageChops.difference(other,patch)).mean[0]
                    shifts.append(min(((dx,dy) for dx in range(-6,7) for dy in range(-6,7)),key=error))
                entry['sampled_body_and_header_shifts_css_px']=shifts
            entry["mean_abs_rgb"]=[round(n,2) for n in ImageStat.Stat(ImageChops.difference(ref,img)).mean]
        spec["pages"].append(entry)
    docx=root/(key+".docx")
    if docx.exists():
        with zipfile.ZipFile(docx) as z:
            doc=ET.fromstring(z.read("word/document.xml"))
        words="".join(e.text or "" for e in doc.iter("{http://schemas.openxmlformats.org/wordprocessingml/2006/main}t"))
        spec["docx_markers"]=re.findall(r"段末\s*(\d{2})",words)
    report[key]=spec
(root/"comparison.json").write_text(json.dumps(report,indent=2,ensure_ascii=False),encoding="utf-8")
print({k:(v["preview_pages"],v["pdf_pages"]) for k,v in report.items()})
