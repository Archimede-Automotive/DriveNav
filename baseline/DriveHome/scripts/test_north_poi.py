import unittest
from build_north_poi import poi,category

class PoiTest(unittest.TestCase):
    def test_unnamed_post(self):
        title,context,tokens,cat=poi({"amenity":"post_office"})
        self.assertEqual(title,"Ufficio postale")
        self.assertIn("ufficio postale",tokens)
        self.assertNotIn("poste italiane",tokens)
        self.assertEqual(cat,"post_office")
    def test_operator(self):
        title,context,tokens,cat=poi({"amenity":"post_office","operator":"Example Post","addr:city":"Example Town"})
        self.assertEqual(title,"Example Post")
        self.assertIn("example post",tokens)
        self.assertIn("Example Town",context)
    def test_company(self):
        title,context,tokens,cat=poi({"man_made":"works","name":"Example Factory","official_name":"Example Manufacturing Ltd","alt_name":"Example Works","short_name":"EM"})
        self.assertIn("example manufacturing ltd",tokens)
        self.assertIn("example works",tokens)
        self.assertEqual(cat,"works")
    def test_exclude_non_destinations(self):
        self.assertIsNone(poi({"landuse":"industrial"}))
        self.assertIsNone(poi({"building":"house","name":"Example"}))
        self.assertIsNone(poi({"office":"company","name":"Example","access":"private"}))
        self.assertIsNone(poi({"shop":"supermarket","name":"Example","disused":"yes"}))
    def test_existing_category(self):
        self.assertIn("supermercato",poi({"shop":"supermarket","brand":"Example Market"})[2])
if __name__=="__main__":
    unittest.main()
