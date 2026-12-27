import unittest
import pathlib, shutil, subprocess, tempfile
from unittest.mock import patch
from source_contract import parse_probe,validate_probe,GIB,timestamp
MD5="a"*32+"  italy-261213.osm.pbf\n"
HEAD="HTTP/1.1 302 Found\r\nLocation: https://download.geofabrik.de/\r\n\r\nHTTP/2 200\r\ncontent-length: "+str(2*GIB)+"\r\nlast-modified: Mon, 14 Dec 2026 00:00:00 GMT\r\n"
class Tests(unittest.TestCase):
    def test_exact_source(self):
        p=parse_probe(HEAD,MD5);validate_probe(p);self.assertEqual(p["status"],"UNSEALED")
    def test_wrong_file(self):
        with self.assertRaises(ValueError):parse_probe(HEAD,MD5.replace("261213","latest"))
    def test_http_failure(self):
        with self.assertRaises(ValueError):parse_probe(HEAD.replace("200","404"),MD5)
    def test_small_response(self):
        with self.assertRaises(ValueError):parse_probe(HEAD.replace(str(2*GIB),"100"),MD5)
    def test_mutable_source_rejected(self):
        p=parse_probe(HEAD,MD5);p["source_url"]=p["source_url"].replace("261213","latest")
        with self.assertRaises(ValueError):validate_probe(p)
    def test_invalid_hash(self):
        p=parse_probe(HEAD,MD5);p["publisher_md5"]="invalid"
        with self.assertRaises(ValueError):validate_probe(p)
    def test_partial_pbf_explicit_format(self):
        p=pathlib.Path("source.pbf.part")
        with patch("source_contract.subprocess.check_output",return_value="2026-12-13T21:20:59Z\n") as call:
            self.assertEqual(timestamp(p),"2026-12-13T21:20:59Z")
            call.assert_called_once_with(["osmium","fileinfo","--input-format=pbf","-g","header.option.osmosis_replication_timestamp",str(p)],text=True)
    def test_wrong_timestamp_rejected(self):
        with patch("source_contract.subprocess.check_output",return_value="2026-12-14T21:20:59Z\n"):
            with self.assertRaises(ValueError): timestamp(pathlib.Path("source.pbf.part"))
    @unittest.skipUnless(shutil.which("osmium"),"osmium-tool unavailable")
    def test_real_partial_pbf_header(self):
        with tempfile.TemporaryDirectory() as d:
            root=pathlib.Path(d)
            xml=root/"tiny.osm"
            xml.write_text('<osm version="0.6" generator="test"><node id="1" lat="44" lon="11" version="1"/></osm>')
            pbf=root/"source.pbf"
            subprocess.run(["osmium","cat","--output-header=osmosis_replication_timestamp=2026-12-13T21:20:59Z","-o",str(pbf),str(xml)],check=True)
            partial=root/"source.pbf.part"
            pbf.rename(partial)
            self.assertEqual(timestamp(partial),"2026-12-13T21:20:59Z")
            partial.write_bytes(b"not a PBF")
            with self.assertRaises(subprocess.CalledProcessError): timestamp(partial)
if __name__=="__main__":unittest.main()
