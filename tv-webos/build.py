# python3 build.py  ->  IPK
import tarfile,io,json,os,gzip
os.chdir(os.path.dirname(os.path.abspath(__file__)))
info=json.load(open('app/appinfo.json',encoding='utf-8'));i,v=info['id'],info['version']
def tgz(files):
    b=io.BytesIO()
    with tarfile.open(fileobj=b,mode='w:gz',format=tarfile.GNU_FORMAT) as t:
        dirs=set()
        for name,data in files:
            p=name.split('/')
            for k in range(1,len(p)):
                d='/'.join(p[:k])
                if d not in dirs:
                    dirs.add(d);x=tarfile.TarInfo(d);x.type=tarfile.DIRTYPE;x.mode=0o755;t.addfile(x)
            x=tarfile.TarInfo(name);x.size=len(data);x.mode=0o644;t.addfile(x,io.BytesIO(data))
    return b.getvalue()
data=[(f'usr/palm/applications/{i}/{f}',open('app/'+f,'rb').read()) for f in sorted(os.listdir('app'))]
data.append((f'usr/palm/packages/{i}/packageinfo.json',json.dumps({"id":i,"version":v,"app":i}).encode()))
ctl=f"Package: {i}\nVersion: {v}\nSection: misc\nPriority: optional\nArchitecture: all\nInstalled-Size: {sum(len(d) for _,d in data)}\nMaintainer: N/A <nobody@example.com>\nDescription: AsanNet TV\nwebOS-Package-Format-Version: 2\nwebOS-Packager-Version: x.y.x\n"
with open(f'{i}_{v}_all.ipk','wb') as o:
    o.write(b'!<arch>\n')
    for n,d in(('debian-binary',b'2.0\n'),('control.tar.gz',tgz([('control',ctl.encode())])),('data.tar.gz',tgz(data))):
        o.write(f'{n:<16}{0:<12}{0:<6}{0:<6}{"100644":<8}{len(d):<10}`\n'.encode()+d+(b'\n' if len(d)%2 else b''))
