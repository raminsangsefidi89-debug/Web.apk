class_name UI
extends CanvasLayer
# ---------- رابط کاربری فارسی (پورت از index.html نسخهٔ وب) ----------
# توجه: از اموجی استفاده نشده چون فونت وزیر پوشش نمی‌دهد (جایگزین متنی)

signal action(name: String)
signal option(kind: String, value: String)

const COLORS := ["#e63946", "#f4a261", "#2a9d8f", "#38bdf8", "#a78bfa",
	"#f8fafc", "#1f2937", "#fbbf24", "#ec4899", "#65a30d"]

var input := {"gas": false, "brake": false, "left": false, "right": false}

var root: Control
var screens := {}
var hud_root: Control
var lbl_time: Label
var lbl_score: Label
var lbl_gate: Label
var lbl_speed: Label
var lbl_toast: Label
var lbl_best: Label
var bars := {}
var chip_groups := {}
var swatches: Array = []

var font_reg: Font
var font_bold: Font
var font_black: Font

var _toast_tween: Tween

func _ready() -> void:
	layer = 10
	font_reg = load("res://fonts/Vazirmatn-Regular.ttf")
	font_bold = load("res://fonts/Vazirmatn-Bold.ttf")
	font_black = load("res://fonts/Vazirmatn-Black.ttf")

	root = Control.new()
	root.name = "UIRoot"
	root.set_anchors_preset(Control.PRESET_FULL_RECT)
	root.mouse_filter = Control.MOUSE_FILTER_IGNORE
	var theme := Theme.new()
	theme.default_font = font_reg
	theme.default_font_size = 17
	root.theme = theme
	add_child(root)

	_build_splash()
	_build_menu()
	_build_garage()
	_build_help()
	_build_hud()
	_build_pause()
	_build_gameover()
	set_screen("splash")

# ---------- استایل‌ها ----------
func _sb(bg: Color, radius: int = 14, border: Color = Color.TRANSPARENT, bw: int = 0) -> StyleBoxFlat:
	var s := StyleBoxFlat.new()
	s.bg_color = bg
	s.set_corner_radius_all(radius)
	s.set_content_margin_all(14)
	if bw > 0:
		s.border_color = border
		s.set_border_width_all(bw)
	return s

func _btn(text: String, kind: String = "normal", width: float = 300.0) -> Button:
	var b := Button.new()
	b.text = text
	b.custom_minimum_size = Vector2(width, 52)
	b.focus_mode = Control.FOCUS_NONE
	b.mouse_default_cursor_shape = Control.CURSOR_POINTING_HAND
	b.add_theme_font_override("font", font_bold)
	b.add_theme_font_size_override("font_size", 18)
	match kind:
		"primary":
			b.add_theme_stylebox_override("normal", _sb(Color("#f59e0b"), 14))
			b.add_theme_stylebox_override("hover", _sb(Color("#fbbf24"), 14))
			b.add_theme_stylebox_override("pressed", _sb(Color("#d97706"), 14))
			b.add_theme_color_override("font_color", Color.WHITE)
			b.add_theme_color_override("font_hover_color", Color.WHITE)
			b.add_theme_color_override("font_pressed_color", Color.WHITE)
		"warn":
			b.add_theme_stylebox_override("normal", _sb(Color("#e63946"), 14))
			b.add_theme_stylebox_override("hover", _sb(Color("#f0555f"), 14))
			b.add_theme_stylebox_override("pressed", _sb(Color("#c62b38"), 14))
			b.add_theme_color_override("font_color", Color.WHITE)
			b.add_theme_color_override("font_hover_color", Color.WHITE)
			b.add_theme_color_override("font_pressed_color", Color.WHITE)
		_:
			b.add_theme_stylebox_override("normal", _sb(Color("#f1ead9"), 14))
			b.add_theme_stylebox_override("hover", _sb(Color("#e8dfc8"), 14))
			b.add_theme_stylebox_override("pressed", _sb(Color("#dcd2b8"), 14))
	return b

func _title(text: String, size: int = 30) -> Label:
	var l := Label.new()
	l.text = text
	l.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	l.add_theme_font_override("font", font_black)
	l.add_theme_font_size_override("font_size", size)
	return l

func _muted(text: String) -> Label:
	var l := Label.new()
	l.text = text
	l.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	l.add_theme_color_override("font_color", Color(0.42, 0.38, 0.32))
	return l

func _panel(margin: int = 26) -> PanelContainer:
	var p := PanelContainer.new()
	var s := _sb(Color("#fffdf6"), 22)
	s.set_content_margin_all(margin)
	s.shadow_color = Color(0, 0, 0, 0.18)
	s.shadow_size = 14
	s.shadow_offset = Vector2(0, 6)
	p.add_theme_stylebox_override("panel", s)
	return p

func _screen() -> Control:
	var c := Control.new()
	c.set_anchors_preset(Control.PRESET_FULL_RECT)
	c.visible = false
	root.add_child(c)
	return c

# ---------- اسپلش ----------
func _build_splash() -> void:
	var s := _screen()
	screens["splash"] = s
	var bg := ColorRect.new()
	bg.color = Color("#f3e6d0")
	bg.set_anchors_preset(Control.PRESET_FULL_RECT)
	s.add_child(bg)
	var center := CenterContainer.new()
	center.set_anchors_preset(Control.PRESET_FULL_RECT)
	s.add_child(center)
	var box := VBoxContainer.new()
	box.add_theme_constant_override("separation", 10)
	center.add_child(box)
	var ramin := Label.new()
	ramin.text = "رامین"
	ramin.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	ramin.add_theme_font_override("font", font_black)
	ramin.add_theme_font_size_override("font_size", 96)
	ramin.add_theme_color_override("font_color", Color("#e63946"))
	box.add_child(ramin)
	box.add_child(_title("ماشین‌ساز ۳D را می‌سازد", 26))
	var load_l := _muted("در حال آماده‌سازی گاراژ")
	load_l.modulate.a = 0.75
	box.add_child(load_l)

# ---------- منوی اصلی ----------
func _build_menu() -> void:
	var s := _screen()
	screens["menu"] = s
	var center := CenterContainer.new()
	center.set_anchors_preset(Control.PRESET_FULL_RECT)
	s.add_child(center)
	var box := VBoxContainer.new()
	box.add_theme_constant_override("separation", 14)
	center.add_child(box)
	box.add_child(_title("ماشین‌ساز ۳D", 54))
	box.add_child(_muted("ماشینت رو بساز، رنگ بزن، برو تو پیست!"))
	var credit := _muted("ساختهٔ رامین")
	credit.add_theme_color_override("font_color", Color("#b08900"))
	credit.modulate.a = 0.9
	box.add_child(credit)
	box.add_child(HSeparator.new())
	var b1 := _btn("ساخت ماشین", "primary", 320)
	b1.pressed.connect(func(): action.emit("go_garage"))
	box.add_child(b1)
	var b2 := _btn("رانندگی سریع", "warn", 320)
	b2.pressed.connect(func(): action.emit("quick_drive"))
	box.add_child(b2)
	var b3 := _btn("راهنما", "normal", 320)
	b3.pressed.connect(func(): action.emit("help"))
	box.add_child(b3)
	lbl_best = Label.new()
	lbl_best.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	lbl_best.add_theme_font_override("font", font_bold)
	lbl_best.add_theme_color_override("font_color", Color("#8a6d00"))
	box.add_child(lbl_best)

# ---------- گاراژ ----------
func _build_garage() -> void:
	var s := _screen()
	screens["garage"] = s
	var center := CenterContainer.new()
	center.set_anchors_preset(Control.PRESET_FULL_RECT)
	s.add_child(center)
	var panel := _panel(24)
	center.add_child(panel)
	var outer := VBoxContainer.new()
	outer.add_theme_constant_override("separation", 12)
	panel.add_child(outer)
	outer.add_child(_title("گاراژ — ماشینت رو بساز", 28))

	var grid := HBoxContainer.new()
	grid.add_theme_constant_override("separation", 34)
	outer.add_child(grid)

	var left := VBoxContainer.new()
	left.add_theme_constant_override("separation", 12)
	left.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	grid.add_child(left)
	var right := VBoxContainer.new()
	right.add_theme_constant_override("separation", 12)
	right.custom_minimum_size = Vector2(330, 0)
	grid.add_child(right)

	# ستون چپ: گزینه‌ها
	left.add_child(_section_label("حالت بدنه"))
	chip_groups["mode"] = _chips(left, ["normal", "sport", "offroad"], ["معمولی", "اسپرت", "آفرود"], "mode")
	left.add_child(_section_label("رنگ بدنه"))
	var sw := HFlowContainer.new()
	sw.add_theme_constant_override("h_separation", 10)
	sw.add_theme_constant_override("v_separation", 10)
	left.add_child(sw)
	for i in COLORS.size():
		var b := Button.new()
		b.custom_minimum_size = Vector2(44, 44)
		b.focus_mode = Control.FOCUS_NONE
		var sb := _sb(Color(COLORS[i]), 22, Color("#f59e0b"), 0)
		b.add_theme_stylebox_override("normal", sb)
		b.add_theme_stylebox_override("hover", sb)
		var idx := i
		b.pressed.connect(func(): option.emit("color", COLORS[idx]))
		sw.add_child(b)
		swatches.append(b)
	left.add_child(_section_label("سایز چرخ"))
	chip_groups["wheels"] = _chips(left, ["std", "sport", "offroad"], ["استاندارد", "کوچک اسپرت", "بزرگ آفرود"], "wheels")
	left.add_child(_section_label("بال عقب (اسپویلر)"))
	chip_groups["spoiler"] = _chips(left, ["off", "on"], ["ندارد", "دارد"], "spoiler")

	# ستون راست: مشخصات + توضیح پیست
	right.add_child(_section_label("مشخصات"))
	for st in [["speed", "سرعت"], ["accel", "شتاب"], ["grip", "چسبندگی"]]:
		var row := HBoxContainer.new()
		row.add_theme_constant_override("separation", 10)
		right.add_child(row)
		var lb := Label.new()
		lb.text = st[1]
		lb.custom_minimum_size = Vector2(76, 0)
		row.add_child(lb)
		var bar := ProgressBar.new()
		bar.show_percentage = false
		bar.custom_minimum_size = Vector2(210, 20)
		bar.size_flags_vertical = Control.SIZE_SHRINK_CENTER
		bar.max_value = 100
		var track := _sb(Color(0, 0, 0, 0.12), 10)
		track.set_content_margin_all(0)
		var fill := _sb(Color("#f59e0b"), 10)
		fill.set_content_margin_all(0)
		bar.add_theme_stylebox_override("background", track)
		bar.add_theme_stylebox_override("fill", fill)
		row.add_child(bar)
		bars[st[0]] = bar
	right.add_child(_section_label("پیست اتاق اسباب‌بازی"))
	var info := _muted("دور پیست ۶ نقطه کنترل دارد\nاز میان مخروطی‌ها رد شو و امتیاز بگیر!\nزمان هر مرحله: ۹۰ ثانیه")
	info.add_theme_color_override("font_color", Color(0.45, 0.42, 0.36))
	right.add_child(info)

	var actions := HBoxContainer.new()
	actions.alignment = BoxContainer.ALIGNMENT_CENTER
	actions.add_theme_constant_override("separation", 16)
	outer.add_child(actions)
	var drive := _btn("شروع رانندگی", "primary", 280)
	drive.pressed.connect(func(): action.emit("drive"))
	actions.add_child(drive)
	var back := _btn("بازگشت", "normal", 160)
	back.pressed.connect(func(): action.emit("garage_back"))
	actions.add_child(back)

func _section_label(t: String) -> Label:
	var l := Label.new()
	l.text = t
	l.add_theme_font_override("font", font_bold)
	l.add_theme_font_size_override("font_size", 19)
	l.add_theme_color_override("font_color", Color("#7c5e10"))
	return l

func _chips(parent: Control, values: Array, labels: Array, kind: String) -> Dictionary:
	var row := HBoxContainer.new()
	row.add_theme_constant_override("separation", 8)
	parent.add_child(row)
	var group := {}
	for i in values.size():
		var b := Button.new()
		b.text = labels[i]
		b.focus_mode = Control.FOCUS_NONE
		b.custom_minimum_size = Vector2(96, 42)
		b.add_theme_font_override("font", font_bold)
		b.add_theme_stylebox_override("normal", _sb(Color(0, 0, 0, 0.08), 20))
		b.add_theme_stylebox_override("hover", _sb(Color(0, 0, 0, 0.14), 20))
		var v: String = values[i]
		b.pressed.connect(func(): option.emit(kind, v))
		row.add_child(b)
		group[v] = b
	return group

# ---------- راهنما ----------
func _build_help() -> void:
	var s := _screen()
	screens["help"] = s
	var center := CenterContainer.new()
	center.set_anchors_preset(Control.PRESET_FULL_RECT)
	s.add_child(center)
	var panel := _panel(26)
	center.add_child(panel)
	var box := VBoxContainer.new()
	box.add_theme_constant_override("separation", 12)
	box.custom_minimum_size = Vector2(520, 0)
	panel.add_child(box)
	box.add_child(_title("راهنما", 30))
	var items := [
		"گاز / ترمز — دکمه‌های سمت راست صفحه",
		"چپ / راست — دکمه‌های سمت چپ صفحه",
		"روی کامپیوتر: کلیدهای جهت‌نما یا WASD",
		"از دروازه‌های زرد به ترتیب رد شو",
		"مخروط‌ها را بزن تا امتیاز بگیری",
		"به بلوک‌ها و میز برخورد نکن!",
		"دکمه بازگشت اندروید: خروج از رانندگی به گاراژ",
	]
	for t in items:
		var l := Label.new()
		l.text = "•  " + t
		l.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
		l.custom_minimum_size = Vector2(500, 0)
		box.add_child(l)
	var ok := _btn("فهمیدم!", "primary", 240)
	ok.pressed.connect(func(): action.emit("help_back"))
	var row := HBoxContainer.new()
	row.alignment = BoxContainer.ALIGNMENT_CENTER
	row.add_child(ok)
	box.add_child(row)

# ---------- HUD ----------
func _build_hud() -> void:
	hud_root = Control.new()
	hud_root.set_anchors_preset(Control.PRESET_FULL_RECT)
	hud_root.visible = false
	hud_root.mouse_filter = Control.MOUSE_FILTER_IGNORE
	root.add_child(hud_root)

	var top := HBoxContainer.new()
	top.set_anchors_preset(Control.PRESET_TOP_WIDE)
	top.offset_left = 14
	top.offset_right = -14
	top.offset_top = 12
	top.offset_bottom = 70
	top.add_theme_constant_override("separation", 8)
	top.mouse_filter = Control.MOUSE_FILTER_IGNORE
	hud_root.add_child(top)

	var p1 := _pill("زمان  ۹۰")
	top.add_child(p1[0])
	lbl_time = p1[1]
	var p2 := _pill("امتیاز  ۰")
	top.add_child(p2[0])
	lbl_score = p2[1]
	var p3 := _pill("دروازه  ۰/۶")
	top.add_child(p3[0])
	lbl_gate = p3[1]

	var spacer := Control.new()
	spacer.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	top.add_child(spacer)
	var pause_b := Button.new()
	pause_b.text = "توقف"
	pause_b.focus_mode = Control.FOCUS_NONE
	pause_b.custom_minimum_size = Vector2(84, 46)
	pause_b.add_theme_font_override("font", font_bold)
	pause_b.add_theme_stylebox_override("normal", _sb(Color(0, 0, 0, 0.45), 14))
	pause_b.add_theme_stylebox_override("hover", _sb(Color(0, 0, 0, 0.6), 14))
	pause_b.add_theme_color_override("font_color", Color.WHITE)
	pause_b.pressed.connect(func(): action.emit("pause"))
	top.add_child(pause_b)

	# پیام میانی (toast)
	lbl_toast = Label.new()
	lbl_toast.set_anchors_preset(Control.PRESET_CENTER_TOP)
	lbl_toast.offset_top = 130
	lbl_toast.offset_bottom = 184
	lbl_toast.offset_left = -300
	lbl_toast.offset_right = 300
	lbl_toast.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	lbl_toast.add_theme_font_override("font", font_black)
	lbl_toast.add_theme_font_size_override("font_size", 34)
	lbl_toast.add_theme_color_override("font_color", Color("#fde047"))
	lbl_toast.add_theme_color_override("font_shadow_color", Color(0, 0, 0, 0.7))
	lbl_toast.add_theme_constant_override("shadow_offset_x", 2)
	lbl_toast.add_theme_constant_override("shadow_offset_y", 2)
	lbl_toast.modulate.a = 0
	hud_root.add_child(lbl_toast)

	# سرعت
	var speed_box := PanelContainer.new()
	speed_box.set_anchors_preset(Control.PRESET_CENTER_BOTTOM)
	speed_box.offset_top = -96
	speed_box.offset_bottom = -26
	speed_box.offset_left = -86
	speed_box.offset_right = 86
	speed_box.mouse_filter = Control.MOUSE_FILTER_IGNORE
	var ss := _sb(Color(0.04, 0.06, 0.1, 0.72), 16)
	ss.set_content_margin_all(8)
	speed_box.add_theme_stylebox_override("panel", ss)
	hud_root.add_child(speed_box)
	lbl_speed = Label.new()
	lbl_speed.text = "۰  km/h"
	lbl_speed.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	lbl_speed.add_theme_font_override("font", font_black)
	lbl_speed.add_theme_font_size_override("font_size", 30)
	lbl_speed.add_theme_color_override("font_color", Color("#fbbf24"))
	speed_box.add_child(lbl_speed)

	# پد فرمان (چپ)
	var pad_l := HBoxContainer.new()
	pad_l.set_anchors_preset(Control.PRESET_BOTTOM_LEFT)
	pad_l.offset_left = 14
	pad_l.offset_right = 198
	pad_l.offset_bottom = -16
	pad_l.offset_top = -96
	pad_l.add_theme_constant_override("separation", 12)
	pad_l.mouse_filter = Control.MOUSE_FILTER_IGNORE
	hud_root.add_child(pad_l)
	pad_l.add_child(_pedal("چپ", "left", Color(0, 0, 0, 0.4), Vector2(86, 80)))
	pad_l.add_child(_pedal("راست", "right", Color(0, 0, 0, 0.4), Vector2(86, 80)))

	# پد پدال (راست)
	var pad_r := VBoxContainer.new()
	pad_r.set_anchors_preset(Control.PRESET_BOTTOM_RIGHT)
	pad_r.offset_left = -124
	pad_r.offset_right = -14
	pad_r.offset_bottom = -16
	pad_r.offset_top = -176
	pad_r.add_theme_constant_override("separation", 12)
	pad_r.mouse_filter = Control.MOUSE_FILTER_IGNORE
	hud_root.add_child(pad_r)
	pad_r.add_child(_pedal("گاز", "gas", Color(0.13, 0.6, 0.3, 0.65), Vector2(110, 78)))
	pad_r.add_child(_pedal("ترمز", "brake", Color(0.85, 0.2, 0.2, 0.65), Vector2(110, 78)))

func _pill(text: String) -> Array:
	var p := PanelContainer.new()
	var s := _sb(Color(1, 1, 1, 0.82), 999)
	s.set_content_margin_all(8)
	s.set_content_margin_left(14)
	s.set_content_margin_right(14)
	p.add_theme_stylebox_override("panel", s)
	p.mouse_filter = Control.MOUSE_FILTER_IGNORE
	var l := Label.new()
	l.text = text
	l.add_theme_font_override("font", font_bold)
	p.add_child(l)
	return [p, l]

func _pedal(text: String, key: String, bg: Color, size: Vector2) -> Button:
	var b := Button.new()
	b.text = text
	b.custom_minimum_size = size
	b.focus_mode = Control.FOCUS_NONE
	b.add_theme_font_override("font", font_black)
	b.add_theme_font_size_override("font_size", 22)
	var s := _sb(bg, 18)
	s.set_content_margin_all(6)
	b.add_theme_stylebox_override("normal", s)
	b.add_theme_stylebox_override("hover", s)
	b.add_theme_stylebox_override("pressed", _sb(Color(bg.r, bg.g, bg.b, minf(bg.a + 0.2, 1.0)), 18))
	b.add_theme_color_override("font_color", Color.WHITE)
	b.button_down.connect(func(): input[key] = true)
	b.button_up.connect(func(): input[key] = false)
	b.pressed.connect(func(): input[key] = false)
	return b

# ---------- توقف ----------
func _build_pause() -> void:
	var s := _screen()
	screens["pause"] = s
	var center := CenterContainer.new()
	center.set_anchors_preset(Control.PRESET_FULL_RECT)
	s.add_child(center)
	var panel := _panel(26)
	center.add_child(panel)
	var box := VBoxContainer.new()
	box.add_theme_constant_override("separation", 12)
	box.custom_minimum_size = Vector2(300, 0)
	panel.add_child(box)
	box.add_child(_title("توقف", 30))
	for pair in [["ادامه", "resume", "primary"], ["گاراژ", "to_garage", "normal"], ["منوی اصلی", "to_menu", "normal"]]:
		var b := _btn(pair[0], pair[2], 280)
		var a: String = pair[1]
		b.pressed.connect(func(): action.emit(a))
		box.add_child(b)

# ---------- پایان بازی ----------
var lbl_final_score: Label
var lbl_final_gates: Label
var lbl_final_best: Label

func _build_gameover() -> void:
	var s := _screen()
	screens["gameover"] = s
	var center := CenterContainer.new()
	center.set_anchors_preset(Control.PRESET_FULL_RECT)
	s.add_child(center)
	var panel := _panel(28)
	center.add_child(panel)
	var box := VBoxContainer.new()
	box.add_theme_constant_override("separation", 8)
	panel.add_child(box)
	box.add_child(_title("پایان زمان!", 32))
	lbl_final_score = Label.new()
	lbl_final_score.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	lbl_final_score.add_theme_font_override("font", font_black)
	lbl_final_score.add_theme_font_size_override("font_size", 64)
	lbl_final_score.add_theme_color_override("font_color", Color("#f59e0b"))
	box.add_child(lbl_final_score)
	lbl_final_gates = _muted("")
	box.add_child(lbl_final_gates)
	lbl_final_best = Label.new()
	lbl_final_best.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	lbl_final_best.add_theme_font_override("font", font_bold)
	lbl_final_best.add_theme_color_override("font_color", Color("#8a6d00"))
	box.add_child(lbl_final_best)
	var credit := _muted("ساختهٔ رامین")
	credit.modulate.a = 0.85
	box.add_child(credit)
	var row := HBoxContainer.new()
	row.alignment = BoxContainer.ALIGNMENT_CENTER
	row.add_theme_constant_override("separation", 10)
	box.add_child(row)
	for pair in [["دوباره", "retry", "primary"], ["گاراژ", "over_garage", "normal"], ["منو", "over_menu", "normal"]]:
		var b := _btn(pair[0], pair[2], 150)
		var a: String = pair[1]
		b.pressed.connect(func(): action.emit(a))
		row.add_child(b)

# ---------- API برای main ----------
func set_screen(name: String) -> void:
	for k in screens:
		screens[k].visible = (k == name)
	hud_root.visible = false

func show_hud(on: bool) -> void:
	for k in screens:
		screens[k].visible = false
	hud_root.visible = on

func set_hud(time_v: int, score_v: int, gate_v: int, gate_total: int) -> void:
	lbl_time.text = "زمان  " + U.fa(time_v)
	lbl_score.text = "امتیاز  " + U.fa(score_v)
	lbl_gate.text = "دروازه  " + U.fa(gate_v) + "/" + U.fa(gate_total)

func set_speed(kmh: float) -> void:
	lbl_speed.text = U.fa(int(round(kmh))) + "  km/h"

func show_toast(text: String) -> void:
	if _toast_tween:
		_toast_tween.kill()
	lbl_toast.text = text
	lbl_toast.modulate.a = 1.0
	_toast_tween = create_tween()
	_toast_tween.tween_interval(0.9)
	_toast_tween.tween_property(lbl_toast, "modulate:a", 0.0, 0.35)

func set_best(v: int) -> void:
	lbl_best.text = "بهترین امتیاز: " + U.fa(v)

func set_stats(speed: float, accel: float, grip: float) -> void:
	bars["speed"].value = speed * 100.0
	bars["accel"].value = accel * 100.0
	bars["grip"].value = grip * 100.0

func set_final(score_v: int, gates_v: int, lap_v: int, best_v: int, is_record: bool) -> void:
	lbl_final_score.text = U.fa(score_v)
	lbl_final_gates.text = "دروازه‌ها: " + U.fa(gates_v) + " — دور کامل: " + U.fa(lap_v)
	lbl_final_best.text = ("رکورد جدید! " if is_record else "بهترین رکورد: ") + U.fa(maxi(score_v, best_v))

func sync_selection(cfg: Dictionary) -> void:
	_apply_chip("mode", cfg.get("mode", "normal"))
	_apply_chip("wheels", cfg.get("wheels", "std"))
	_apply_chip("spoiler", "on" if cfg.get("spoiler", false) else "off")
	for i in swatches.size():
		var sb := swatches[i].get_theme_stylebox("normal") as StyleBoxFlat
		sb.border_width_bottom = 4 if COLORS[i] == cfg.get("color", COLORS[0]) else 0
		sb.border_width_top = 4 if COLORS[i] == cfg.get("color", COLORS[0]) else 0
		sb.border_width_left = 4 if COLORS[i] == cfg.get("color", COLORS[0]) else 0
		sb.border_width_right = 4 if COLORS[i] == cfg.get("color", COLORS[0]) else 0
		swatches[i].queue_redraw()

func _apply_chip(kind: String, value: String) -> void:
	if not chip_groups.has(kind):
		return
	for v in chip_groups[kind]:
		var b: Button = chip_groups[kind][v]
		var sel: bool = (v == value)
		var s: StyleBoxFlat
		if sel:
			s = _sb(Color("#f59e0b"), 20)
			b.add_theme_color_override("font_color", Color.WHITE)
		else:
			s = _sb(Color(0, 0, 0, 0.08), 20)
			b.add_theme_color_override("font_color", Color(0.2, 0.18, 0.15))
		b.add_theme_stylebox_override("normal", s)
		b.add_theme_stylebox_override("hover", _sb(Color("#fbbf24"), 20) if sel else _sb(Color(0, 0, 0, 0.14), 20))
