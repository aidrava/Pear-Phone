#!/usr/bin/env python3
"""Refreshes app/src/main/assets/store/seed.json from Project Gutenberg's OPDS shelves (first-run store, shown before the network answers)."""
import json,re,time,urllib.request,xml.etree.ElementTree as E,os
B='https://www.gutenberg.org/ebooks/'
S=[('Popular Now','search.opds/?sort_order=downloads'),('Fiction','bookshelf/645.opds'),('Classics','bookshelf/649.opds'),('Mystery & Thrillers','bookshelf/640.opds'),
('Science Fiction & Fantasy','bookshelf/638.opds'),('Children & Young Adults','bookshelf/636.opds'),('History','bookshelf/655.opds'),('Adventure','bookshelf/644.opds'),('Romance','bookshelf/639.opds'),
('Short Stories','bookshelf/634.opds'),('Humour','bookshelf/641.opds'),('Poetry','bookshelf/637.opds'),('Biographies','bookshelf/643.opds'),('Philosophy','bookshelf/691.opds'),('Travel','bookshelf/648.opds'),('Myths & Legends','bookshelf/646.opds')]
A='{http://www.w3.org/2005/Atom}'; out=[]
for name,u in S:
    r=urllib.request.Request(B+u,headers={'User-Agent':'Mozilla/5.0 (Linux; Android 10) PearBooks/1.0'})
    x=E.fromstring(urllib.request.urlopen(r,timeout=60).read()); books=[]
    for e in x.iter(A+'entry'):
        m=re.search(r'/ebooks/(\d+)\.opds$',e.findtext(A+'id') or '')
        if m: books.append([int(m[1]),' '.join(e.findtext(A+'title').split()),' '.join((e.findtext(A+'content') or '').split())])
    out.append({'name':name,'path':u,'books':books}); time.sleep(1)
p=os.path.join(os.path.dirname(__file__),'../app/src/main/assets/store/seed.json')
json.dump(out,open(p,'w'),ensure_ascii=False,separators=(',',':')); print('OK',sum(len(s['books']) for s in out))
