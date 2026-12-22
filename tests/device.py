"""Test sur téléphone de développement avec ADB, écran déverrouillé."""
import subprocess
import time
import xml.etree.ElementTree as ET
import re

def shell(*args):
    return subprocess.check_output(["adb","shell",*args],text=True).strip()

def read():
    return tuple(shell("settings","get","system",key) for key in
                 ("screen_brightness_mode","screen_brightness"))

def button(name):
    shell("uiautomator","dump","/data/local/tmp/light.xml")
    tree=ET.fromstring(shell("cat","/data/local/tmp/light.xml"))
    node=next((x for x in tree.iter() if x.get("text")==name and
               x.get("enabled")=="true" and x.get("clickable")=="true"),None)
    if node is None:
        raise RuntimeError("Bouton indisponible : "+name)
    x,y,r,b=map(int,re.findall(r"\d+",node.get("bounds")))
    shell("input","tap",str((x+r)//2),str((y+b)//2))
    time.sleep(2)

shell("am","start","-W","-n","fr.phoneauto.brightness/.Home")
before=read()
try:
    button("Activer")
    assert read()[0]=="0", "Mode manuel attendu"
    assert "fr.phoneauto.brightness/.Control" in shell("dumpsys","activity","services","fr.phoneauto.brightness")
finally:
    button("Désactiver")
after=read()
assert after[0]==before[0]
if before[0]=="0":
    assert after==before, (before,after)
print("Activation et restauration validées")
