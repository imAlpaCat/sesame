"""Bundle the prototype into one file that opens anywhere, and the page the README banner is a picture of: python build.py"""
from pathlib import Path
d = Path(__file__).parent
assets = d.parents[2] / "app/src/main/assets"
read = lambda n: (d / n).read_text(encoding="utf8")
scene = f'const FRAG=`{(assets / "doorway.frag").read_text(encoding="utf8")}`,LIGHT={(assets / "daylight.json").read_text(encoding="utf8")};{read("scene.js")}'
(d / "banner.html").write_text(read("banner.html.in").replace("/*SCENE*/", scene), encoding="utf8", newline="\n")
(d / "index.html").write_text(
    '<!DOCTYPE html>\n<html lang="zh-CN"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">'
    f'<title>芝麻 Sesame 界面原型</title><style>{read("app.css")}</style></head>\n<body>{read("body.html")}'
    f'<script>{scene}</script><script>{read("app.js")}</script></body></html>\n', encoding="utf8", newline="\n")
