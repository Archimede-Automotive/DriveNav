import json
import os
import pathlib
import sqlite3
import unittest
from build_pilot_v2 import Builder, PolicyProcess, grid_cells, canonical, policy_tags

class PilotTest(unittest.TestCase):
    def test_geometry_and_provenance(self):
        db=sqlite3.connect(":memory:")
        db.execute("PRAGMA foreign_keys=ON")
        def fake(raw):
            return ("EXPLICIT_OSM:50",)*4 if json.loads(raw).get("maxspeed")=="50" else ("UNKNOWN:MISSING_TAG",)*4
        b=Builder(db,fake)
        b.way(1,{"highway":"primary","maxspeed":"50","name":"Fixture","bridge":"yes"},
              [(11,45.0,9.0),(12,45.0,9.011)])
        b.way(2,{"highway":"residential"},[(12,45.0,9.011),(13,45.0,9.012)])
        r=b.finish({"country":"IT"})
        self.assertEqual(r["totals"]["ways"],2)
        self.assertEqual(r["totals"]["edges"],2)
        self.assertGreater(r["grid_rows"],2)
        self.assertEqual(db.execute("SELECT from_node,to_node FROM edge ORDER BY id").fetchall(),[(11,12),(12,13)])
        self.assertEqual(db.execute("SELECT name FROM way WHERE id=1").fetchone(),("Fixture",))
        self.assertEqual(r["coverage_percent"]["legacy_any_metres"],r["coverage_percent"]["dry_any_metres"])
        self.assertEqual(db.execute("SELECT count(*) FROM speed_profile").fetchone(),(2,))
        db.close()
    def test_grid(self):
        self.assertEqual(list(grid_cells((-1,-1),(0,0))),[(-1,-1),(-1,0),(0,-1),(0,0)])
        with self.assertRaises(ValueError): list(grid_cells((0,-1790000000),(0,1790000000)))
    @unittest.skipUnless(os.environ.get("PILOT_JAR"),"build-time jar not supplied")
    def test_actual_kotlin_bridge(self):
        with PolicyProcess(pathlib.Path(os.environ["PILOT_JAR"])) as p:
            tags=canonical(policy_tags({"highway":"motorway","maxspeed":"IT:motorway","name":"not in profile"}))
            self.assertEqual(p.resolve(tags),("ENCODED_IMPLICIT:130","UNKNOWN:DIRECTION","UNKNOWN:CONDITIONAL","UNKNOWN:DIRECTION"))
            tags=canonical(policy_tags({"highway":"primary","source:maxspeed":"IT:urban"}))
            self.assertEqual(p.resolve(tags),("ENCODED_IMPLICIT:50",)*4)
            self.assertEqual(p.resolve(canonical({"highway":"primary","maxspeed":"50","maxspeed:conditional":"30 @ (wet)"})),("UNKNOWN:CONDITIONAL",)*4)

if __name__=="__main__": unittest.main()
