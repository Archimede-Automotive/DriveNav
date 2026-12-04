import gzip
import pathlib
import tempfile
import unittest
from preindex_country_search import build

class PreindexTest(unittest.TestCase):
    def test_skip_only_unsearchable_rows_and_validate_input_count(self):
        with tempfile.TemporaryDirectory() as d:
            base=pathlib.Path(d)
            source=base/"fixture.gz"
            with gzip.open(source,"wt",encoding="utf-8") as f:
                f.write("DRIVEHOME-SEARCH-1\tIT\t"+"a"*64+"\n")
                f.write("STREET\tVia Prova\tTestville\t44.0\t11.0\tVia Prova\n")
                f.write("STREET\t...\t\t44.0\t11.0\t...\n")
                f.write("ADDRESS\tVia Prova 15\t12345\t44.0\t11.0\tVia Prova 15\n")
                f.write("POI\tTest Coop\tSupermercato\t44.0\t11.0\tCoop\n")
                f.write("END\t4\n")
            info=build(source,base/"test.sqlite","IT")
            self.assertEqual(info["input_records"],4)
            self.assertEqual(info["records"],3)
            self.assertEqual(info["skipped_empty_tokens"],1)
if __name__=="__main__":
    unittest.main()
