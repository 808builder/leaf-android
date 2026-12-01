import unittest
from runtime_paths import relative

class RuntimePathTests(unittest.TestCase):
    def test_relocated_and_unprefixed_paths(self):
        for prefix in ("","./","RELOC/","./RELOC/","texmf-dist/"):
            self.assertEqual(relative(prefix+"tex/generic/epsf/epsf.sty"),"tex/generic/epsf/epsf.sty")
        self.assertEqual(relative("bibtex/bst/example.bst"),"bibtex/bst/example.bst")
    def test_metadata_and_nonruntime_paths_are_not_resources(self):
        for path in ("tlpkg/tlpobj/epsf.tlpobj","doc/epsf/epsf.pdf","fonts/map/a.map","RELOC",""):
            self.assertIsNone(relative(path))
    def test_traversal_is_rejected(self):
        for path in ("/tex/a.sty","tex/../a.sty","RELOC/../../tex/a.sty"):
            with self.assertRaises(ValueError):relative(path)

if __name__=="__main__":unittest.main()
