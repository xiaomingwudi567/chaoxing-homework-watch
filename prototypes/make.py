#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成三套界面高保真原型图（只影响外观，不改功能）"""
import math
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter

FONT = "/system/fonts/NotoSansCJK-Regular.ttc"
W, H = 786, 1704          # 2x of 393x852
OUT = "/root/workspace/cxapp/prototypes"


def f(sz, bold=False):
    # index 2 = Simplified Chinese
    return ImageFont.truetype(FONT, sz, index=2)


def hx(s):
    s = s.lstrip("#")
    return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4))


def grad(size, c1, c2, angle=90):
    """线性渐变，angle=90 表示上→下"""
    w, h = size
    a = math.radians(angle)
    xs = np.linspace(0, 1, w)[None, :]
    ys = np.linspace(0, 1, h)[:, None]
    t = xs * math.cos(a) + ys * math.sin(a)
    t = (t - t.min()) / (t.max() - t.min() + 1e-9)
    c1 = np.array(hx(c1), float)
    c2 = np.array(hx(c2), float)
    arr = c1[None, None, :] * (1 - t[..., None]) + c2[None, None, :] * t[..., None]
    return Image.fromarray(arr.astype(np.uint8), "RGB")


def radial_blob(img, center, radius, color, alpha=90):
    """柔和光晕"""
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    cx, cy = center
    steps = 26
    for i in range(steps, 0, -1):
        r = radius * i / steps
        a = int(alpha * (1 - i / steps) ** 1.6)
        d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=hx(color) + (a,))
    layer = layer.filter(ImageFilter.GaussianBlur(18))
    img.alpha_composite(layer)


def shadow(img, box, radius, blur=18, opacity=40):
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    x0, y0, x1, y1 = box
    d.rounded_rectangle([x0, y0 + 6, x1, y1 + 6], radius=radius, fill=(20, 26, 40, opacity))
    layer = layer.filter(ImageFilter.GaussianBlur(blur))
    img.alpha_composite(layer)


def card(img, box, radius=26, fill="#FFFFFF", sh=True, border=None):
    if sh:
        shadow(img, box, radius)
    if isinstance(fill, tuple) and len(fill) == 4:
        layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
        dl = ImageDraw.Draw(layer)
        dl.rounded_rectangle(box, radius=radius, fill=fill)
        img.alpha_composite(layer)
        if border:
            d2 = ImageDraw.Draw(img)
            d2.rounded_rectangle(box, radius=radius, outline=hx(border), width=2)
        return
    d = ImageDraw.Draw(img)
    d.rounded_rectangle(box, radius=radius, fill=hx(fill) if isinstance(fill, str) else fill,
                        outline=hx(border) if border else None,
                        width=2 if border else 0)


def txt(d, xy, s, size, color, bold=False, anchor="la"):
    d.text(xy, s, font=f(size), fill=hx(color) if isinstance(color, str) else color, anchor=anchor)


def pill(d, xy, label, size, bg, fg, padx=18, pady=8, radius=99):
    x, y = xy
    tw = d.textlength(label, font=f(size))
    d.rounded_rectangle([x, y, x + tw + padx * 2, y + size + pady * 2], radius=radius,
                        fill=bg if isinstance(bg, tuple) else hx(bg))
    txt(d, (x + padx, y + pady - 1), label, size, fg)


# ══════════════════════════════════════════════════════════
# 方案 A —— 晨曦（浅色 + 蓝紫渐变头图 + 白色浮卡）
# ══════════════════════════════════════════════════════════
def design_a():
    img = grad((W, H), "#EEF2FF", "#FBFBFE", 90).convert("RGBA")
    radial_blob(img, (120, 60), 420, "#7C9CFF", 110)
    radial_blob(img, (700, 180), 380, "#B48CFF", 90)

    d = ImageDraw.Draw(img)
    # 头部
    txt(d, (48, 96), "作业哨兵", 46, "#1B2340")
    txt(d, (48, 158), "独立运行 · 常驻下拉栏 + 桌面组件", 22, "#6B7391")

    # 状态胶囊
    pill(d, (48, 214), "● 已绑定", 20, "#DCE7FF", "#2B5BD7")
    pill(d, (196, 214), "小组件 1", 20, "#E8E0FF", "#6A44D6")

    # 主卡：倒计时
    card(img, [44, 292, W - 44, 560], 34)
    txt(d, (78, 320), "最近一门未交", 22, "#8A90A8")
    txt(d, (74, 352), "3天20h", 92, "#1B2340")
    txt(d, (78, 462), "LPM应用", 30, "#333B57")
    txt(d, (78, 496), "EDA技术（信息工程专业） · 截止 12-01 12:00", 21, "#8A90A8")
    # 进度
    d.rounded_rectangle([78, 534, W - 78, 542], radius=4, fill=hx("#E4E8F5"))
    d.rounded_rectangle([78, 534, 78 + int((W - 156) * 0.22), 542], radius=4,
                        fill=hx("#5B7CF7"))
    # 右侧圆形进度
    cx, cy, r = W - 132, 380, 56
    d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=hx("#E4E8F5"), width=13)
    d.arc([cx - r, cy - r, cx + r, cy + r], -90, -90 + int(360 * 0.22),
          fill=hx("#5B7CF7"), width=13)
    txt(d, (cx, cy - 12), "22%", 30, "#5B7CF7", anchor="ma")
    txt(d, (cx, cy + 22), "已用", 17, "#8A90A8", anchor="ma")

    # 操作区
    y = 604
    card(img, [44, y, W - 44, y + 96], 26, fill="#5B7CF7", sh=False)
    txt(d, (W // 2, y + 48), "立即刷新", 30, "#FFFFFF", anchor="mm")

    y2 = y + 120
    for i, (label, col) in enumerate([("启动哨兵", "#FFFFFF"), ("免清理设置", "#FFFFFF")]):
        x0 = 44 + i * ((W - 88) // 2 + 12)
        x1 = x0 + (W - 88) // 2 - 12
        card(img, [x0, y2, x1, y2 + 92], 24, fill=col, border="#DDE3F4")
        txt(d, ((x0 + x1) // 2, y2 + 46), label, 26, "#2B3350", anchor="mm")

    # 未交作业
    txt(d, (48, y2 + 148), "未交作业", 30, "#1B2340")
    txt(d, (200, y2 + 156), "1 门", 22, "#5B7CF7")

    iy = y2 + 206
    card(img, [44, iy, W - 44, iy + 200], 28)
    d.rounded_rectangle([44, iy, 52, iy + 200], radius=4, fill=hx("#FF9F5A"))
    txt(d, (82, iy + 28), "3天20h", 40, "#FF7A45")
    pill(d, (W - 200, iy + 30), "待提交", 19, "#FFEDE3", "#E2612A")
    txt(d, (82, iy + 96), "LPM应用", 28, "#2B3350")
    txt(d, (82, iy + 140), "EDA技术（信息工程专业）", 22, "#8A90A8")
    txt(d, (82, iy + 168), "截止 12-01 12:00", 21, "#A8AEC4")

    # 底部次要操作
    by = iy + 240
    for i, label in enumerate(["重新扫码登录", "退出登录", "粘贴 COOKIE 绑定"]):
        d.rounded_rectangle([44, by + i * 84, W - 44, by + i * 84 + 70], radius=20,
                            outline=hx("#E1E6F3"), width=2)
        txt(d, (W // 2, by + i * 84 + 35), label, 24, "#79819B", anchor="mm")

    # Home indicator
    d.rounded_rectangle([W // 2 - 100, H - 24, W // 2 + 100, H - 14], radius=5, fill=hx("#C9CFE0"))
    return img


# ══════════════════════════════════════════════════════════
# 方案 B —— 夜航（深色玻璃拟态，与桌面组件同色系）
# ══════════════════════════════════════════════════════════
def design_b():
    img = grad((W, H), "#10131F", "#1A1E2E", 90).convert("RGBA")
    radial_blob(img, (110, 90), 460, "#3B5BDB", 105)
    radial_blob(img, (720, 300), 420, "#7048E8", 95)
    radial_blob(img, (420, 1400), 460, "#1C7ED6", 55)

    d = ImageDraw.Draw(img)
    txt(d, (48, 96), "作业哨兵", 46, "#F2F5FF")
    txt(d, (48, 158), "清后台也不掉线 · 常驻倒计时", 22, "#8B93B0")

    pill(d, (48, 214), "● 已绑定", 20, (59, 91, 219, 70), "#8FB0FF")
    pill(d, (196, 214), "小组件 1", 20, (112, 72, 232, 70), "#C0AEFF")

    # 主卡（玻璃）
    card(img, [44, 292, W - 44, 560], 34, fill=(255, 255, 255, 16), sh=False,
         border="#2A3050")
    txt(d, (78, 320), "最近一门未交", 22, "#8B93B0")
    txt(d, (74, 352), "3天20h", 92, "#FFFFFF")
    txt(d, (78, 462), "LPM应用", 30, "#DDE3F5")
    txt(d, (78, 496), "EDA技术（信息工程专业） · 截止 12-01 12:00", 21, "#8B93B0")

    bx0, bx1 = 78, W - 78
    d.rounded_rectangle([bx0, 534, bx1, 542], radius=4, fill=hx("#2A3050"))
    d.rounded_rectangle([bx0, 534, bx0 + int((bx1 - bx0) * 0.22), 542], radius=4,
                        fill=hx("#6C8BFF"))

    cx, cy, r = W - 132, 380, 56
    d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=hx("#2A3050"), width=13)
    d.arc([cx - r, cy - r, cx + r, cy + r], -90, -90 + int(360 * 0.22),
          fill=hx("#8AB4F8"), width=13)
    txt(d, (cx, cy - 12), "22%", 30, "#8AB4F8", anchor="ma")
    txt(d, (cx, cy + 22), "已用", 17, "#8B93B0", anchor="ma")

    # 主按钮：渐变
    y = 604
    btn = grad((W - 88, 96), "#4C6FFF", "#7B5CFF", 0).convert("RGBA")
    mask = Image.new("L", btn.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, btn.size[0] - 1, btn.size[1] - 1], radius=26, fill=255)
    img.paste(btn, (44, y), mask)
    txt(d, (W // 2, y + 48), "立即刷新", 30, "#FFFFFF", anchor="mm")

    y2 = y + 120
    for i, label in enumerate(["启动哨兵", "免清理设置"]):
        x0 = 44 + i * ((W - 88) // 2 + 12)
        x1 = x0 + (W - 88) // 2 - 12
        d.rounded_rectangle([x0, y2, x1, y2 + 92], radius=24,
                            fill=hx("#1E2338"), outline=hx("#2A3050"), width=2)
        txt(d, ((x0 + x1) // 2, y2 + 46), label, 26, "#DDE3F5", anchor="mm")

    txt(d, (48, y2 + 148), "未交作业", 30, "#F2F5FF")
    txt(d, (200, y2 + 156), "1 门", 22, "#8AB4F8")

    iy = y2 + 206
    d.rounded_rectangle([44, iy, W - 44, iy + 200], radius=28,
                        fill=hx("#1E2338"), outline=hx("#2A3050"), width=2)
    d.rounded_rectangle([44, iy + 20, 49, iy + 180], radius=3, fill=hx("#FF9F5A"))
    txt(d, (82, iy + 28), "3天20h", 40, "#FFB37A")
    pill(d, (W - 200, iy + 30), "待提交", 19, (255, 159, 90, 45), "#FFB37A")
    txt(d, (82, iy + 96), "LPM应用", 28, "#E8ECF7")
    txt(d, (82, iy + 140), "EDA技术（信息工程专业）", 22, "#8B93B0")
    txt(d, (82, iy + 168), "截止 12-01 12:00", 21, "#6C7392")

    by = iy + 240
    for i, label in enumerate(["重新扫码登录", "退出登录", "粘贴 COOKIE 绑定"]):
        d.rounded_rectangle([44, by + i * 84, W - 44, by + i * 84 + 70], radius=20,
                            outline=hx("#252B45"), width=2)
        txt(d, (W // 2, by + i * 84 + 35), label, 24, "#7C84A3", anchor="mm")

    d.rounded_rectangle([W // 2 - 100, H - 24, W // 2 + 100, H - 14], radius=5, fill=hx("#3A4160"))
    return img


# ══════════════════════════════════════════════════════════
# 方案 C —— 朝气（暖渐变 + 大圆环 + 卡片浮层）
# ══════════════════════════════════════════════════════════
def design_c():
    img = grad((W, H), "#FFF3E9", "#FFF9F5", 90).convert("RGBA")
    radial_blob(img, (90, 40), 380, "#FFB27A", 120)
    radial_blob(img, (720, 120), 340, "#FF8FA3", 85)

    d = ImageDraw.Draw(img)
    txt(d, (48, 96), "作业哨兵", 46, "#4A2A18")
    txt(d, (48, 158), "还剩多少时间，一眼就知道", 22, "#8E6A55")

    pill(d, (48, 214), "● 已绑定", 20, "#FFE3CE", "#C2551F")
    pill(d, (196, 214), "小组件 1", 20, "#FFE0E6", "#C2395B")

    # 大圆环卡
    card(img, [44, 292, W - 44, 660], 36)
    cx, cy, r = W // 2, 300 + 150, 96
    d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=hx("#FFE9DA"), width=20)
    d.arc([cx - r, cy - r, cx + r, cy + r], -90, -90 + int(360 * 0.22),
          fill=hx("#FF7A45"), width=20)
    txt(d, (cx, cy - 34), "3天20h", 62, "#4A2A18", anchor="ma")
    txt(d, (cx, cy + 40), "已用 22%", 22, "#A98470", anchor="ma")

    txt(d, (78, 552), "LPM应用", 32, "#4A2A18")
    txt(d, (78, 596), "EDA技术（信息工程专业）", 22, "#8E6A55")
    txt(d, (W - 78, 552), "截止 12-01 12:00", 21, "#A98470", anchor="ra")

    y = 700
    btn = grad((W - 88, 96), "#FF8A4C", "#FF5E7E", 0).convert("RGBA")
    mask = Image.new("L", btn.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, btn.size[0] - 1, btn.size[1] - 1], radius=28, fill=255)
    img.paste(btn, (44, y), mask)
    txt(d, (W // 2, y + 48), "立即刷新", 30, "#FFFFFF", anchor="mm")

    y2 = y + 120
    for i, label in enumerate(["启动哨兵", "免清理设置"]):
        x0 = 44 + i * ((W - 88) // 2 + 12)
        x1 = x0 + (W - 88) // 2 - 12
        card(img, [x0, y2, x1, y2 + 92], 24, fill="#FFFFFF")
        txt(d, ((x0 + x1) // 2, y2 + 46), label, 26, "#4A2A18", anchor="mm")

    txt(d, (48, y2 + 148), "未交作业", 30, "#4A2A18")
    txt(d, (200, y2 + 156), "1 门", 22, "#FF7A45")

    iy = y2 + 206
    card(img, [44, iy, W - 44, iy + 196], 28)
    d.rounded_rectangle([44, iy + 18, 50, iy + 178], radius=3, fill=hx("#FF7A45"))
    txt(d, (82, iy + 26), "3天20h", 40, "#FF7A45")
    pill(d, (W - 200, iy + 28), "待提交", 19, "#FFEADC", "#D9501A")
    txt(d, (82, iy + 94), "LPM应用", 28, "#4A2A18")
    txt(d, (82, iy + 138), "EDA技术（信息工程专业）", 22, "#8E6A55")
    txt(d, (82, iy + 166), "截止 12-01 12:00", 21, "#B99A88")

    by = iy + 236
    for i, label in enumerate(["重新扫码登录", "退出登录", "粘贴 COOKIE 绑定"]):
        d.rounded_rectangle([44, by + i * 84, W - 44, by + i * 84 + 70], radius=20,
                            outline=hx("#F3DCCB"), width=2)
        txt(d, (W // 2, by + i * 84 + 35), label, 24, "#A98470", anchor="mm")

    d.rounded_rectangle([W // 2 - 100, H - 24, W // 2 + 100, H - 14], radius=5, fill=hx("#DFC3AE"))
    return img


if __name__ == "__main__":
    import os
    os.makedirs(OUT, exist_ok=True)
    for name, fn in [("A-晨曦浅色", design_a), ("B-夜航深色", design_b), ("C-朝气暖色", design_c)]:
        im = fn().convert("RGB")
        p = f"{OUT}/{name}.png"
        im.save(p, quality=95)
        print("saved", p, im.size)
