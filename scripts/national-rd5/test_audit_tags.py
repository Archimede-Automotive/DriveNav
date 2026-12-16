import unittest,sqlite3
from audit_tags import decode_tags

class AuditTagsTest(unittest.TestCase):
    def test_real_v2_column_layout(self):
        with sqlite3.connect(":memory:") as db:
            db.execute("CREATE TABLE way(id INTEGER, highway TEXT NOT NULL, tags_json TEXT NOT NULL)")
            db.executemany("INSERT INTO way VALUES(?,?,?)",[
                (73851088,"tertiary",'{"surface":"asphalt"}'),
                (235193073,"unclassified",'{"access":"destination","motor_vehicle":"delivery","motorcar":"destination","surface":"asphalt"}')])
            records={wid:decode_tags(h,t) for wid,h,t in db.execute("SELECT id,highway,tags_json FROM way")}
            self.assertEqual(records[73851088],{"highway":"tertiary","surface":"asphalt"})
            self.assertEqual(records[235193073]["highway"],"unclassified")
            self.assertEqual(records[235193073]["motorcar"],"destination")
            self.assertEqual(records[235193073]["motor_vehicle"],"delivery")
    def test_conflict_or_missing_class_rejected(self):
        for h,t in [("",'{}'),("primary",'{"highway":"service"}'),("primary",'[]'),("primary",'{"access":true}')]:
            with self.assertRaises(ValueError):decode_tags(h,t)
if __name__=="__main__":unittest.main()
