"""python3 tools/fotos-test/fotos_test.py: a escolha da fatia e da foto (sem rede)."""
import importlib, os, sys, unittest
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..')); F = importlib.import_module('fotos-destaque'); A = 16 / 9
def dentro(fx, x, l, asp=A): larg = F.LARG / asp; x0 = fx / 100 * (1 - larg); return x0 - 0.005 <= x and x + l <= x0 + larg + 0.005
class T(unittest.TestCase):
    def test_uma_cara_fica_inteira(self):
        for x in (0.02, 0.3, 0.6, 0.85): s, fx = F.janela([(x, .2, .12, .28, .9)], A); self.assertTrue(s > 0 and dentro(fx, x, .12), (x, fx))
    def test_duas_caras_longe_escolhe_uma_inteira(self):
        s, fx = F.janela([(.05, .1, .15, .4, .9), (.6, .1, .16, .4, .9)], A); self.assertTrue(dentro(fx, .05, .15) or dentro(fx, .6, .16))
    def test_duas_caras_juntas_ficam_as_duas(self):
        s, fx = F.janela([(.4, .15, .12, .3, .9), (.56, .15, .12, .3, .9)], A); self.assertTrue(dentro(fx, .4, .12) and dentro(fx, .56, .12))
    def test_sem_caras_fica_o_ponto_de_sempre(self): self.assertIsNone(F.janela([], A)[1])
    def test_foto_desfocada_perde(self): self.assertGreater(F.nota(.17, 140, 556), F.nota(.26, 5, 38))
unittest.main()
