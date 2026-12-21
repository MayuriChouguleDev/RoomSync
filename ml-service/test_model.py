import unittest
from model import rank
def candidate(i,scores): return {"id":i,"factors":[{"score":s,"weight":w} for s,w in zip(scores,[40,35,25])]}
class MatchTest(unittest.TestCase):
    def test_ideal(self):
        r=rank([candidate(1,[100,100,100]),candidate(2,[50,75,100]),candidate(3,[80,90,90])])
        self.assertEqual([x["id"] for x in r],[1,3,2]);self.assertEqual(r[0]["score"],100)
    def test_empty(self):self.assertEqual(rank([]),[])
    def test_bounds(self):self.assertEqual(rank([candidate(1,[0,0,0])])[0]["score"],0)
if __name__=="__main__":unittest.main()
