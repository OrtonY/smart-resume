"""Compare Word pagination with and without a separator after the summary table."""
from pathlib import Path
from zipfile import ZipFile

root=Path(__file__).resolve().parent

with ZipFile(root/"modules/ink-before.docx") as src, ZipFile("backend/target/ink-separated.docx","w") as dst:
    for member in src.infolist():
        b=src.read(member)
        if member.filename=="word/document.xml":
            # Keep original namespace declarations and all other bytes unchanged.
            i=b.rindex(b"<w:tbl>")
            b=b[:i]+b'<w:p><w:pPr><w:spacing w:before="0" w:after="0" w:line="20" w:lineRule="exact"/></w:pPr></w:p>'+b[i:]
        dst.writestr(member,b)
