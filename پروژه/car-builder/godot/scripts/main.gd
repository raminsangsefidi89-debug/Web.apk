extends Node3D
# ---------- بازی اصلی: ماشین‌ساز ۳D (پورت کامل از نسخهٔ وب three.js) ----------

enum St { SPLASH, MENU, GARAGE, HELP, DRIVE, PAUSE, GAMEOVER }

var state: int = St.SPLASH

const MENU_CAM_POS := Vector3(0, 25, 46)
const MENU_CAM_LOOK := Vector3(0, 1, 0)
const GARAGE_CAM_POS := Vector3(0, 6.0, 12.0)
const GARAGE_CAM_LOOK := Vector3(0, 1.2, 0)
const DRIVE_CAM_Y := 2.2
const DRIVE_CAM_BACK := 9.0
const LOOK_AHEAD := 1.3
const CAR_RADIUS := 2.15
const GAME_TIME := 90.0

var world: World
var ui: UI
var cam: Camera3D

# ورودی
var k_gas := false
var k_brake := false
var k_left := false
var k_right := false

# وضعیت رانندگی
var car_pos := Vector3(3, 0, 44)
var car_h := PI
var speed := 0.0
var steer_in := 0.0
var cam_x := 0.0
var gate_idx := 0
var score := 0
var gates_passed := 0
var lap_done := 0
var time_left := GAME_TIME
var best := 0
var is_record := false

# دوربین
var cam_pos := MENU_CAM_POS
var cam_look := MENU_CAM_LOOK
var cam_pos_target := MENU_CAM_POS
var cam_look_target := MENU_CAM_LOOK
var cam_lerp := 0.04

# پارکینگ/گاراژ
var car_cfg := {"mode": "normal", "color": "#e63946", "wheels": "std", "spoiler": false}
var car_rig: Dictionary = {}
var car_group: Node3D = null

# صدا
var snd_engine: AudioStreamPlayer
var snd_beep: Dictionary = {}
var engine_stream: AudioStreamWAV

# زمان‌ها
var splash_min := 2.3
var splash_start := 0
var boot_done := false
var headless := false
var selftest := false
var st_phase := 0
var st_timer := 0.0
var st_done := false

var _cfg_file := ConfigFile.new()

func _ready() -> void:
	headless = DisplayServer.get_name() == "headless"
	selftest = headless
	if headless:
		splash_min = 0.4
		# نرخ فریم ثابت تا شمارش frame-based خودکارآزمایش درست کار کند
		Engine.max_fps = 60

	# کیفیت: روی موبایل موبایل-پسند
	if not headless:
		RenderingServer.set_default_clear_color(Color("#f3e6d0"))

	_load_settings()

	# ---- بخش سبک: اولین فریم فوراً اسپلش «رامین» را نشان می‌دهد ----
	ui = UI.new()
	add_child(ui)
	ui.action.connect(_on_action)
	ui.option.connect(_on_option)

	cam = Camera3D.new()
	add_child(cam)
	cam.position = MENU_CAM_POS
	cam_pos = MENU_CAM_POS
	cam_look = MENU_CAM_LOOK
	cam_pos_target = MENU_CAM_POS
	cam_look_target = MENU_CAM_LOOK
	cam.look_at_from_position(cam.position, MENU_CAM_LOOK, Vector3.UP)

	# صداها
	engine_stream = U.make_engine_loop()
	snd_engine = AudioStreamPlayer.new()
	snd_engine.stream = engine_stream
	snd_engine.volume_db = -60.0
	add_child(snd_engine)
	for kind in ["cone", "gate", "lap"]:
		snd_beep[kind] = U.make_beep(940.0, 0.07, 0.3) if kind == "cone" else (
			U.make_beep(660.0, 0.1, 0.3) if kind == "gate" else U.make_beep(880.0, 0.14, 0.3))

	ui.set_best(best)
	print("GODOT_UI_OK")
	if engine_stream != null and snd_beep.size() == 3:
		print("GODOT_AUDIO_OK")

	# یک فریم کامل نمایش داده شود تا اسپلش دیده شود، بعد کار سنگین
	if headless:
		await get_tree().process_frame
	else:
		await RenderingServer.frame_post_draw

	# ---- بخش سنگین: پشت اسپلش ساخته می‌شود ----
	world = World.new()
	add_child(world)

	if CarRig.load_template():
		print("GODOT_CAR_OK")
	else:
		print("GODOT_CAR_FAIL")
	CarRig.recolor(car_cfg["color"])

	_spawn_parked_car()
	print("GODOT_WORLD_OK")
	boot_done = true

func _process(delta: float) -> void:
	var dt := minf(delta, 1.0 / 15.0)

	# شمارش دیواری اسپلش از اولین فریم (با ساخت سنگین هم‌پوشانی دارد)
	if state == St.SPLASH and splash_start == 0:
		splash_start = Time.get_ticks_msec()

	if selftest:
		_run_selftest(dt)
		return

	# تا ساخت دنیا و ماشین تمام نشود، منو نمی‌آید
	if not boot_done:
		return

	match state:
		St.SPLASH:
			if Time.get_ticks_msec() - splash_start >= int(splash_min * 1000.0):
				_to_menu()
		St.GARAGE:
			# چرخش آرام ماشین پارک‌شده
			if car_group:
				car_group.rotation.y += dt * 0.25
		St.DRIVE:
			_do_drive(dt)
		St.PAUSE, St.GAMEOVER, St.MENU, St.HELP:
			pass

	# دوربین همیشه نرم حرکت می‌کند (در حالت رانندگی، _follow_camera خودش این کار را می‌کند)
	if state != St.DRIVE:
		cam_pos = cam_pos.lerp(cam_pos_target, cam_lerp)
		cam_look = cam_look.lerp(cam_look_target, cam_lerp + 0.01)
		cam.position = cam_pos
		cam.look_at_from_position(cam_pos, cam_look, Vector3.UP)

# ---------- ورودی ----------
func _input(event: InputEvent) -> void:
	if event is InputEventKey:
		var k := event as InputEventKey
		match k.keycode:
			KEY_UP, KEY_W: k_gas = k.pressed
			KEY_DOWN, KEY_S: k_brake = k.pressed
			KEY_LEFT, KEY_A: k_left = k.pressed
			KEY_RIGHT, KEY_D: k_right = k.pressed

func _unhandled_input(event: InputEvent) -> void:
	if event is InputEventKey and event.pressed:
		if (event as InputEventKey).keycode == KEY_ESCAPE and state == St.DRIVE:
			_on_action("pause")

func _in_gas() -> bool:
	return k_gas or ui.input["gas"]

func _in_brake() -> bool:
	return k_brake or ui.input["brake"]

func _in_left() -> bool:
	return k_left or ui.input["left"]

func _in_right() -> bool:
	return k_right or ui.input["right"]

# ---------- اکشن‌های UI ----------
func _on_action(name: String) -> void:
	match name:
		"go_garage":
			_beep("gate")
			_open_garage()
		"quick_drive":
			_beep("gate")
			_start_drive()
		"help":
			_beep("cone")
			state = St.HELP
			ui.set_screen("help")
		"garage_back", "help_back":
			_beep("cone")
			_to_menu()
		"drive":
			_beep("gate")
			_start_drive()
		"pause":
			state = St.PAUSE
			ui.set_screen("pause")
			cam_pos_target = cam.position
			cam_look_target = cam_look
			_engine_volume(0.0, true)
		"resume":
			state = St.DRIVE
			ui.show_hud(true)
			# بازگشت نرم دوربین به پشت ماشین
			var behind := car_pos + Vector3(sin(car_h), 0, cos(car_h)) * -DRIVE_CAM_BACK
			cam_pos_target = Vector3(behind.x, DRIVE_CAM_Y, behind.z)
			cam_look_target = Vector3(car_pos.x, LOOK_AHEAD, car_pos.z)
		"to_garage":
			_beep("cone")
			_open_garage()
		"to_menu":
			_beep("cone")
			_to_menu()
		"retry":
			_beep("gate")
			_start_drive()
		"over_garage":
			_beep("cone")
			_open_garage()
		"over_menu":
			_beep("cone")
			_to_menu()

func _on_option(kind: String, value: String) -> void:
	_beep("cone")
	match kind:
		"mode":
			car_cfg["mode"] = value
		"wheels":
			car_cfg["wheels"] = value
		"spoiler":
			car_cfg["spoiler"] = (value == "on")
		"color":
			car_cfg["color"] = value
			CarRig.recolor(value)
	_rebuild_car()
	_sync_garage()

# ---------- صفحه‌ها ----------
func _to_menu() -> void:
	state = St.MENU
	ui.set_screen("menu")
	ui.set_best(best)
	cam_pos_target = MENU_CAM_POS
	cam_look_target = MENU_CAM_LOOK
	cam_lerp = 0.035
	_rebuild_car()
	if car_group:
		car_group.position = Vector3.ZERO
		car_group.rotation = Vector3.ZERO
	_engine_volume(0.0, true)

func _open_garage() -> void:
	state = St.GARAGE
	ui.set_screen("garage")
	_sync_garage()
	cam_pos_target = GARAGE_CAM_POS
	cam_look_target = GARAGE_CAM_LOOK
	cam_lerp = 0.035
	_rebuild_car()
	if car_group:
		car_group.position = Vector3.ZERO
		car_group.rotation = Vector3.ZERO

func _sync_garage() -> void:
	var m: Dictionary = CarRig.MODES.get(car_cfg["mode"], CarRig.MODES["normal"])
	var s: Dictionary = CarRig.SIZES.get(car_cfg["wheels"], CarRig.SIZES["std"])
	ui.sync_selection(car_cfg)
	ui.set_stats(m["speed"] * s["speed"], m["accel"] * s["accel"], m["grip"] * s["grip"])

func _spawn_parked_car() -> void:
	_rebuild_car()
	if car_group:
		car_group.position = Vector3.ZERO
		car_group.rotation = Vector3.ZERO

func _rebuild_car() -> void:
	if car_group:
		car_group.queue_free()
	car_rig = CarRig.build(car_cfg)
	car_group = car_rig["node"]
	add_child(car_group)

# ---------- رانندگی ----------
func _start_drive() -> void:
	state = St.DRIVE
	ui.show_hud(true)
	car_pos = Vector3(3, 0, 44)
	car_h = PI
	speed = 0.0
	steer_in = 0.0
	cam_x = 0.0
	gate_idx = 0
	score = 0
	gates_passed = 0
	lap_done = 0
	time_left = GAME_TIME
	is_record = false
	world.set_gate_states(0)
	_reset_cones()
	if car_group:
		car_group.position = car_pos
		car_group.rotation = Vector3.ZERO
		car_group.rotation.y = car_h
	# دوربین: از همین‌جا نرم به پشت ماشین می‌رود (_follow_camera در هر فریم)
	_engine_volume(0.0)
	ui.set_hud(int(ceil(time_left)), score, gate_idx, world.gates.size())

func _do_drive(dt: float) -> void:
	# ورودی
	var gas := _in_gas()
	var brake := _in_brake()
	var steer := (1.0 if _in_right() else 0.0) - (1.0 if _in_left() else 0.0)

	# محاسبات پیکربندی
	var m: Dictionary = CarRig.MODES.get(car_cfg["mode"], CarRig.MODES["normal"])
	var s: Dictionary = CarRig.SIZES.get(car_cfg["wheels"], CarRig.SIZES["std"])
	var max_speed: float = (20.0 + m["speed"] * 22.0) * s["speed"]
	var accel_f: float = (9.0 + m["accel"] * 14.0) * s["accel"]
	var turn_rate: float = (1.35 + m["grip"] * 1.15) * s["grip"]

	# شتاب/ترمز/ایست
	if gas:
		speed = minf(speed + accel_f * dt, max_speed)
	elif brake:
		speed = maxf(0.0, speed - accel_f * dt)
	else:
		speed = maxf(0.0, speed - speed * 1.35 * dt)

	# فرمان
	steer_in = lerpf(steer_in, steer * 0.95, minf(1.0, dt * 10.0))
	car_h += steer_in * turn_rate * clampf(speed / 12.0, 0.12, 1.0) * dt
	car_h = fposmod(car_h, TAU)
	var dir := Vector3(sin(car_h), 0, cos(car_h))
	car_pos += dir * speed * dt

	# چرخش چرخ‌ها + فرمان + کج شدن
	if car_rig:
		var visual: Node3D = car_rig["visual"]
		var lean_x := clampf(-steer_in * speed / 70.0 * 1.0, -0.35, 0.35)
		var lean_z := clampf(steer_in * speed / 90.0 * 0.6, -0.25, 0.25)
		visual.rotation = Vector3(lean_x, 0.0, lean_z)
		for w in car_rig["wheels"]:
			(w as Node3D).rotate_x(-speed * dt / maxf(CarRig._wheel_r, 0.12))
		for p in car_rig["pivots"]:
			(p as Node3D).rotation.y = steer_in * 0.48
		car_group.position = car_pos
		car_group.rotation.y = car_h

	# دوربین
	_follow_camera(dt)

	# برخورد با موانع
	_collide(dt)

	# دروازه‌ها (موقعیت از زاویهٔ هر دروازه)
	if gate_idx < world.gates.size():
		var ga: float = world.gates[gate_idx]["a"]
		var gx := sin(ga) * World.GATE_R
		var gz := cos(ga) * World.GATE_R
		var d := Vector2(car_pos.x - gx, car_pos.z - gz).length()
		if d < 6.0:
			score += 200
			gates_passed += 1
			gate_idx += 1
			_beep("gate")
			ui.show_toast("نقطه کنترل +" + U.fa(100))
			if gate_idx >= world.gates.size():
				gate_idx = 0
				score += 500
				lap_done += 1
				_beep("lap")
				ui.show_toast("دور کامل! +" + U.fa(500))
				world.set_gate_states(0)
			else:
				world.set_gate_states(gate_idx)

	# زمان
	time_left -= dt
	if time_left <= 0.0:
		_game_over()
		return

	# HUD
	ui.set_hud(int(ceil(maxf(time_left, 0.0))), score, gate_idx, world.gates.size())
	ui.set_speed(speed * 3.6)

	# صدای موتور
	_engine_volume(clampf(speed / 26.0, 0.0, 1.0))

func _follow_camera(dt: float) -> void:
	var lateral := steer_in * 1.1
	cam_x = lerpf(cam_x, lateral, minf(1.0, dt * 4.0))
	var behind := car_pos + Vector3(sin(car_h), 0, cos(car_h)) * -DRIVE_CAM_BACK
	var target := Vector3(behind.x + cam_x, DRIVE_CAM_Y, behind.z)
	var look := Vector3(car_pos.x, LOOK_AHEAD, car_pos.z)
	var k := minf(1.0, dt * 7.0)
	cam_pos = cam_pos.lerp(target, k)
	cam_look = cam_look.lerp(look, k)
	cam_pos_target = cam_pos
	cam_look_target = cam_look
	cam.position = cam_pos
	cam.look_at_from_position(cam_pos, cam_look, Vector3.UP)

func _collide(dt: float) -> void:
	# موانع ثابت (بلوک، مدادشمعی، توپ، برج): عقب راندن
	for o in world.obstacles:
		var dx: float = car_pos.x - o["x"]
		var dz: float = car_pos.z - o["z"]
		var d := sqrt(dx * dx + dz * dz)
		var r: float = CAR_RADIUS + o["r"]
		if d < r and d > 0.001:
			var push: float = r - d
			car_pos.x += dx / d * push
			car_pos.z += dz / d * push
			if o.get("slow", false):
				speed *= 0.7

	# دیوار اتاق
	var lim := world.ROOM - 3.0
	car_pos.x = clampf(car_pos.x, -lim, lim)
	car_pos.z = clampf(car_pos.z, -lim, lim)

	# مخروط‌ها: برخورد و ضربه
	for c in world.cones:
		var n: Node3D = c["node"]
		if c["hit"] > 0.0:
			continue
		var dx2 := car_pos.x - n.position.x
		var dz2 := car_pos.z - n.position.z
		var d2 := sqrt(dx2 * dx2 + dz2 * dz2)
		if d2 < CAR_RADIUS + 0.55 and speed > 2.0:
			c["hit"] = 1.6
			var inv := 1.0 / maxf(d2, 0.01)
			var strength := 2.2 + speed * 0.12
			c["vx"] = -dx2 * inv * strength
			c["vz"] = -dz2 * inv * strength
			c["spin"] = randf_range(5.0, 11.0) * (1.0 if randf() < 0.5 else -1.0)
			n.rotation.x = randf_range(-0.45, 0.45)
			n.rotation.z = randf_range(-0.45, 0.45)
			score += 10
			ui.show_toast("مخروط +" + U.fa(10))
			_beep("cone")

	# آپدیت فیزیک مخروط‌ها + بازگشت به حالت اولیه
	for c in world.cones:
		var n2: Node3D = c["node"]
		if c["hit"] > 0.0:
			c["hit"] -= dt
			n2.position.x += c["vx"] * dt
			n2.position.z += c["vz"] * dt
			var decay := maxf(0.0, 1.0 - 3.0 * dt)
			c["vx"] *= decay
			c["vz"] *= decay
			n2.rotation.y += c["spin"] * dt
			c["spin"] *= maxf(0.0, 1.0 - 2.0 * dt)
		else:
			var dd := Vector2(car_pos.x - n2.position.x, car_pos.z - n2.position.z).length()
			var db := Vector2(car_pos.x - c["bx"], car_pos.z - c["bz"]).length()
			if dd > 5.0 and db > 5.0:
				n2.position.x = lerpf(n2.position.x, c["bx"], dt * 4.0)
				n2.position.z = lerpf(n2.position.z, c["bz"], dt * 4.0)
				n2.rotation.x = lerpf(n2.rotation.x, 0.0, dt * 4.0)
				n2.rotation.z = lerpf(n2.rotation.z, 0.0, dt * 4.0)
				if absf(n2.position.x - c["bx"]) < 0.02:
					n2.position.x = c["bx"]
				if absf(n2.position.z - c["bz"]) < 0.02:
					n2.position.z = c["bz"]

func _game_over() -> void:
	state = St.GAMEOVER
	_engine_volume(0.0, true)
	if score > best:
		best = score
		is_record = true
		_cfg_file.set_value("save", "best", best)
		_cfg_file.save("user://cfg.cfg")
	ui.set_final(score, gates_passed, lap_done, best, is_record)
	ui.set_best(best)
	ui.show_hud(false)
	ui.set_screen("gameover")

func _reset_cones() -> void:
	for c in world.cones:
		var n: Node3D = c["node"]
		n.position = Vector3(c["bx"], 0, c["bz"])
		n.rotation = Vector3.ZERO
		c["hit"] = 0.0
		c["vx"] = 0.0
		c["vz"] = 0.0
		c["spin"] = 0.0

# ---------- صدا ----------
func _beep(kind: String) -> void:
	if not snd_beep.has(kind):
		return
	var p := AudioStreamPlayer.new()
	p.stream = snd_beep[kind]
	p.volume_db = -4.0
	add_child(p)
	p.finished.connect(p.queue_free)
	p.play()

func _engine_volume(amount: float, fade_out: bool = false) -> void:
	if snd_engine == null:
		return
	if amount <= 0.01 and fade_out:
		snd_engine.volume_db = -60.0
		return
	snd_engine.volume_db = -60.0 + amount * 60.0
	if not snd_engine.playing:
		snd_engine.play()

# ---------- تنظیمات ----------
func _load_settings() -> void:
	if _cfg_file.load("user://cfg.cfg") == OK:
		best = _cfg_file.get_value("save", "best", 0)
		car_cfg = _cfg_file.get_value("save", "car", car_cfg)

func _save_settings() -> void:
	_cfg_file.set_value("save", "best", best)
	_cfg_file.set_value("save", "car", car_cfg)
	_cfg_file.save("user://cfg.cfg")

func _exit_tree() -> void:
	_save_settings()

# ---------- selftest بدون نمایشگر (برای CI) ----------
func _run_selftest(dt: float) -> void:
	st_timer += dt
	match st_phase:
		0:
			# آماده‌سازی: منو (منتظر پایان ساخت سنگین)
			if boot_done and st_timer > splash_min + 0.3:
				_to_menu()
				print("GODOT_STATE_MENU")
				st_phase = 1
				st_timer = 0.0
		1:
			if st_timer > 0.4:
				_open_garage()
				print("GODOT_STATE_GARAGE")
				st_phase = 2
				st_timer = 0.0
		2:
			if st_timer > 0.4:
				# تغییر گزینه‌ها برای پوشش کد
				_on_option("mode", "sport")
				_on_option("wheels", "offroad")
				_on_option("spoiler", "on")
				_on_option("color", "#38bdf8")
				_on_option("mode", "normal")
				_on_option("wheels", "std")
				_on_option("spoiler", "off")
				_on_option("color", "#e63946")
				print("GODOT_OPTIONS_OK")
				st_phase = 3
				st_timer = 0.0
		3:
			if st_timer > 0.3:
				_start_drive()
				ui.input["gas"] = true
				print("GODOT_STATE_DRIVE")
				st_phase = 4
				st_timer = 0.0
		4:
			# رانندگی واقعی با فیزیک (گاز روشن)
			_do_drive(dt)
			# یک بار زمان را کم کن تا مسیر پایان بازی واقعاً تست شود
			if st_timer > 2.0 and time_left > 0.05:
				time_left = 0.05
			if state == St.GAMEOVER:
				print("GODOT_STATE_GAMEOVER")
				st_phase = 5
				st_timer = 0.0
			elif st_timer > 6.0:
				print("GODOT_DRIVE_STUCK")
				st_phase = 5
				st_timer = 0.0
		5:
			if st_timer > 0.4:
				_on_action("over_menu")
				if state == St.MENU:
					print("GODOT_STATE_MENU_RETURN")
				st_phase = 6
				st_timer = 0.0
		6:
			if st_timer > 0.3:
				if CarRig.is_loaded():
					print("GODOT_CAR_LOADED")
				if world.gates.size() == 6 and world.cones.size() > 0 and world.obstacles.size() > 0:
					print("GODOT_SCENE_OK")
				print("GODOT_SELFTEST_DONE")
				get_tree().quit(0)
