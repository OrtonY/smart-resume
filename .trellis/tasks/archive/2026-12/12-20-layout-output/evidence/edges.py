"""Additional real API round trips for long entries, invalid input, hidden sections and frozen shares."""
import os, json, re
os.environ['LAYOUT_TEMPLATES']=''
from verify import api, data, root
import pypdfium2 as pdfium
reports={}
for key, paragraph in [('date-rail','单页正文。'),('project-case',''.join(f'【{i:03}】混排英文Benchmark连续词abcdefghijk。' for i in range(160)))]:
    detail=api('/resumes',{'title':'边界样本','templateKey':key})
    path='/resumes/'+detail['id']
    item={**data['content']['workExperience'][0],'description':paragraph, 'startDate':'','endDate':''}
    content={**data['content'],'workExperience':[item],'skills':[{'name':'隐藏标记','level':'熟练'}]}
    layout={'hiddenSections':['skills'],'sectionOrder':['workExperience'],'workExperience':{'entryGap':0,'bodyGap':0,'datePosition':'right'}}
    req={'title':'边界样本','templateKey':key,'content':content,'layout':layout}
    saved=api(path,req,'PUT')
    assert saved['layout']['workExperience']==layout['workExperience']
    try:
        api(path,{**req,'layout':{**layout,'workExperience':{'bodyGap':33}}},'PUT')
    except RuntimeError as ex:
        assert ': 400 ' in str(ex),ex
    else:raise AssertionError('invalid gap accepted')
    share=api(path+'/shares',{'title':'冻结','mode':'SNAPSHOT'})
    api(path,{**req,'layout':{**layout,'workExperience':{'datePosition':'below'}}},'PUT')
    frozen=api('/public/shares/'+share['shareCode'])
    assert frozen['layout']['workExperience']==layout['workExperience']
    pdf=api('/public/shares/'+share['shareCode']+'/export/pdf',binary=True)
    (root/f'edge-{key}.pdf').write_bytes(pdf)
    pages=pdfium.PdfDocument(pdf)
    text=re.sub(r'\s','', ''.join(p.get_textpage().get_text_range() for p in pages))
    report={'pages':len(pages),'full_body':paragraph in text,'hidden_excluded':'隐藏标记' not in text,'snapshot_frozen':True,'zero_gap':True,'out_of_range_rejected':True}
    reports[key]=report
(root/'edges.json').write_text(json.dumps(reports,indent=2),encoding='utf8')
print(reports)
