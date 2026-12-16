import unittest
from source_contract import parse_probe,validate_probe,GIB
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
if __name__=="__main__":unittest.main()
