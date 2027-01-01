"""Instala o APK em um aparelho conectado e confere o básico: abre, navega, grava e reabre com os dados."""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

APP = "app.vereler"
saida = Path("telas-do-emulador")
saida.mkdir(exist_ok=True)


def adb(*args, binario=False):
    r = subprocess.run(["adb", *args], capture_output=True, timeout=120, check=True)
    return r.stdout if binario else r.stdout.decode(errors="replace")


def nos():
    """Elementos da tela; vazio quando ela ainda está mudando e não pode ser lida."""
    saida_dump = adb("shell", "rm -f /sdcard/tela.xml; uiautomator dump /sdcard/tela.xml 2>&1; cat /sdcard/tela.xml 2>/dev/null || true")
    inicio = saida_dump.find("<?xml")
    if inicio < 0:
        print("Tela não lida:", saida_dump.strip())
        return []
    return list(ET.fromstring(saida_dump[inicio:]).iter("node"))


def diagnosticar():
    foto("erro")
    print("Textos na tela:", [t for n in nos() for t in (n.get("text"), n.get("content-desc")) if t])
    print("Em primeiro plano:", re.findall(r"mCurrentFocus=.*", adb("shell", "dumpsys", "window")))
    print("Início:", adb("logcat", "-d", "-s", "ActivityTaskManager:I", "ActivityManager:I")[-3000:])
    pid = adb("shell", f"pidof {APP} || true").strip()
    print("Processo:", pid)
    if pid:
        print(adb("logcat", "-d", f"--pid={pid}")[-6000:])
    print(adb("logcat", "-d", "-b", "crash"))


def centro(n):
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
    return (x1 + x2) // 2, (y1 + y2) // 2


def achar(rotulo, espera=60):
    fim = time.time() + espera
    while time.time() < fim:
        elementos = nos()
        for n in elementos:
            if rotulo in (n.get("text"), n.get("content-desc")):
                return centro(n)
        travado = next((n.get("text") for n in elementos if "isn't responding" in n.get("text", "")), None)
        if travado and "Ver e ler" not in travado:  # outro app do sistema, não o nosso
            print("Aviso do sistema dispensado:", travado)
            x, y = centro(next(n for n in elementos if n.get("text") == "Wait"))
            adb("shell", "input", "tap", str(x), str(y))
        time.sleep(1)
    diagnosticar()
    raise SystemExit(f"Não apareceu na tela: {rotulo}")


def tocar(rotulo):
    x, y = achar(rotulo)
    adb("shell", "input", "tap", str(x), str(y))
    time.sleep(1)


def digitar(texto):
    adb("shell", "input", "text", texto)
    time.sleep(1)


def foto(nome):
    (saida / f"{nome}.png").write_bytes(adb("exec-out", "screencap", "-p", binario=True))


def abrir():
    print(adb("shell", "am", "start", "-W", "-n", f"{APP}/.MainActivity"))


adb("install", "-r", sys.argv[1])
abrir()
achar("Nada por aqui ainda")
foto("1-inicio")

# Série criada à mão, com um episódio marcado.
tocar("Adicionar")
tocar("Adicionar série à mão")
tocar("Título")
digitar("Teste")
tocar("Episódios de cada temporada")
digitar("3,2")
adb("shell", "input", "keyevent", "KEYCODE_BACK")  # fecha o teclado
tocar("Salvar")
tocar("Marcar T1 · E1")
tocar("Amei")
achar("Marcar T1 · E2")
foto("2-serie")

# Diálogo com campo de texto: aberto e parado, só o cursor pode redesenhar a tela.
tocar("Voltar")
if not any(n.get("text") == "Início" for n in nos()):
    tocar("Voltar")
tocar("Livros")
tocar("Definir")
tocar("Quantidade de livros")
time.sleep(3)
adb("shell", "dumpsys", "gfxinfo", APP, "reset")
time.sleep(5)
quadros = int(re.search(r"Total frames rendered: (\d+)", adb("shell", "dumpsys", "gfxinfo", APP))[1])
foto("3-dialogo")
print("Quadros em 5 s com o diálogo parado:", quadros)
if quadros > 60:
    raise SystemExit("O diálogo redesenha sem parar")
digitar("12")
tocar("Salvar")
achar("0 de 12")

# Fechar e abrir de novo mantém os dados.
adb("shell", "am", "force-stop", APP)
abrir()
achar("Teste")
foto("4-reaberto")

falhas = adb("logcat", "-d", "-b", "crash")
if APP in falhas:
    print(falhas)
    raise SystemExit("O app fechou sozinho")
print("Tudo certo")
