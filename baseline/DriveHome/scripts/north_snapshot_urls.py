"""Select a common recent dated HTTPS snapshot for two official Geofabrik extracts."""
import datetime
import pathlib
import re
from html.parser import HTMLParser
from urllib.parse import urljoin,urlsplit

REGIONS=("nord-ovest","nord-est")
HOST="download.geofabrik.de"

class Links(HTMLParser):
    def __init__(self):
        super().__init__()
        self.links=set()
    def handle_starttag(self,tag,attrs):
        if tag=="a" and (href:=dict(attrs).get("href")):
            self.links.add(href)

def candidates(region,html):
    assert region in REGIONS
    base=f"https://{HOST}/europe/italy/{region}/index.html"
    parser=Links()
    parser.feed(html)
    paths=set()
    for href in parser.links:
        u=urlsplit(urljoin(base,href))
        if u.scheme in ("https","http") and u.netloc==HOST and not u.query and not u.fragment:
            paths.add(u.path)
    result={}
    pattern=re.compile(r"/europe/italy/(?:"+region+r"/)?"+region+r"-(\d{6})\.osm\.pbf")
    for path in sorted(paths):
        m=pattern.fullmatch(path)
        if not m or path+".md5" not in paths:
            continue
        try:
            date=datetime.datetime.strptime(m[1],"%y%m%d").date()
        except ValueError:
            continue
        if 0<=(datetime.datetime.now(datetime.timezone.utc).date()-date).days<=14:
            result[m[1]]=f"https://{HOST}"+path
    return result

if __name__=="__main__":
    west,east=[candidates(r,pathlib.Path(r+".html").read_text(encoding="utf-8")) for r in REGIONS]
    common=set(west)&set(east)
    if not common:
        raise SystemExit("No common recent snapshot with checksum")
    day=max(common)
    print(west[day])
    print(east[day])
