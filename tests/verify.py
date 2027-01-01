"""Offline checksum verifier for paw/1. Run with a trusted local export."""
import csv
import hashlib
import io
import json
from pathlib import Path
import sys

columns = 'id,kind,day,account,dest,category,amount,received,note,link,pic,stamp,origin'.split(',')
csv.field_size_limit(1024*1024)

def verify(path):
    text = Path(path).read_bytes().decode('utf-8-sig')
    if text.lstrip().startswith('{'):
        obj = json.loads(text)
        if obj['format'] != 'paw/1':
            raise ValueError('version')
        expected = obj['sha256']
        records = [[r[k] for k in columns] for r in obj['records']]
    else:
        rows = list(csv.reader(io.StringIO(text, newline=''), strict=True))
        if rows[0] != columns or rows[-1][0] != 'paw/1':
            raise ValueError('header or footer')
        expected = rows[-1][1]
        records = rows[1:-1]
    digest = hashlib.sha256()
    for row in records:
        if len(row)!=len(columns) or not all(isinstance(s,str) for s in row):
            raise ValueError('fields')
        buffer = io.StringIO(newline='')
        csv.writer(buffer, quoting=csv.QUOTE_ALL, lineterminator='\n').writerow(row)
        digest.update(buffer.getvalue().encode())
    if digest.hexdigest()!=expected:
        raise ValueError('checksum mismatch')
    print('PASS', path, len(records), expected)

if __name__ == '__main__':
    for file in sys.argv[1:]:
        verify(file)
