class_name World
extends Node3D
# ---------- ساخت اتاق اسباب‌بازی، پیست مسابقه و دکور (پورت از نسخهٔ وب) ----------

const WALL_H := 42.0
const ROOM := 152.0
const GATE_R := 34.0
const GATE_N := 6

var gates: Array = []
var cones: Array = []
var obstacles: Array = []
var sun: DirectionalLight3D

var gate_mat_idle: StandardMaterial3D
var gate_mat_next: StandardMaterial3D
var gate_mat_done: StandardMaterial3D

func _ready() -> void:
	randomize()
	_build_environment()
	_build_floor_walls()
	_build_track()
	_build_gates()
	_build_cones()
	_build_scenery()
	_build_castle()
	_build_rug()

# ---------- نور، آسمان، تون‌مپینگ ----------
func _build_environment() -> void:
	var we := WorldEnvironment.new()
	var env := Environment.new()
	env.background_mode = Environment.BG_COLOR
	env.background_color = Color("#f3e6d0")
	env.ambient_light_source = Environment.AMBIENT_SOURCE_COLOR
	env.ambient_light_color = Color("#fff4e0")
	env.ambient_light_energy = 0.7
	env.tonemap_mode = Environment.TONE_MAPPER_ACES
	env.tonemap_exposure = 1.15
	env.fog_enabled = true
	env.fog_light_color = Color("#f3e6d0")
	env.fog_density = 0.0025
	we.environment = env
	add_child(we)

	# خورشید گرم با سایهٔ بلادرنگ
	sun = DirectionalLight3D.new()
	sun.light_color = Color("#ffe8c4")
	sun.light_energy = 1.25
	sun.position = Vector3(40, 70, -90)
	sun.shadow_enabled = true
	sun.directional_shadow_max_distance = 240.0
	add_child(sun)
	sun.look_at(Vector3.ZERO)

	# نور گرم پنجره
	var win := OmniLight3D.new()
	win.light_color = Color("#fff0cf")
	win.light_energy = 1.6
	win.omni_range = 260.0
	win.omni_attenuation = 2.0
	win.position = Vector3(30, 24, -ROOM + 8)
	add_child(win)

	# بازتاب محیط برای بدنهٔ ماشین
	var probe := ReflectionProbe.new()
	probe.size = Vector3(ROOM * 2, WALL_H, ROOM * 2)
	probe.origin_offset = Vector3(0, WALL_H * 0.5, 0)
	probe.update_mode = ReflectionProbe.UPDATE_ONCE
	probe.intensity = 1.0
	add_child(probe)

# ---------- کف چوبی، کاغذدیواری، سقف، پنجره ----------
func _build_floor_walls() -> void:
	var floor_mesh := PlaneMesh.new()
	floor_mesh.size = Vector2(304, 304)
	var floor_mi := MeshInstance3D.new()
	floor_mi.mesh = floor_mesh
	var fm := StandardMaterial3D.new()
	fm.albedo_texture = U.wood_floor_texture()
	fm.uv1_scale = Vector3(14, 14, 1)
	fm.roughness = 0.9
	fm.texture_filter = BaseMaterial3D.TEXTURE_FILTER_LINEAR_WITH_MIPMAPS_ANISOTROPIC
	floor_mi.material_override = fm
	add_child(floor_mi)

	var wall_mat := StandardMaterial3D.new()
	wall_mat.albedo_texture = U.wallpaper_texture()
	wall_mat.uv1_scale = Vector3(14, 1.4, 1)
	wall_mat.roughness = 1.0
	wall_mat.texture_filter = BaseMaterial3D.TEXTURE_FILTER_LINEAR_WITH_MIPMAPS_ANISOTROPIC
	for w in [
		[0.0, -ROOM, 0.0],
		[0.0, ROOM, PI],
		[-ROOM, 0.0, PI / 2.0],
		[ROOM, 0.0, -PI / 2.0],
	]:
		var wm := MeshInstance3D.new()
		var pm := PlaneMesh.new()
		pm.size = Vector2(ROOM * 2, WALL_H)
		wm.mesh = pm
		wm.position = Vector3(w[0], WALL_H * 0.5, w[1])
		wm.rotation = Vector3(PI / 2.0, w[2], 0.0)
		wm.material_override = wall_mat
		add_child(wm)

	# سقف
	var ceil_mi := MeshInstance3D.new()
	var cm := PlaneMesh.new()
	cm.size = Vector2(ROOM * 2, ROOM * 2)
	ceil_mi.mesh = cm
	ceil_mi.position = Vector3(0, WALL_H, 0)
	ceil_mi.rotation = Vector3(PI, 0, 0)
	var cmat := StandardMaterial3D.new()
	cmat.albedo_color = Color("#f6efe3")
	cmat.roughness = 1.0
	ceil_mi.material_override = cmat
	add_child(ceil_mi)

	# پنجرهٔ درخشان
	var glow := MeshInstance3D.new()
	var gp := PlaneMesh.new()
	gp.size = Vector2(44, 18)
	glow.mesh = gp
	glow.position = Vector3(30, 24, -ROOM + 0.5)
	glow.rotation = Vector3(PI / 2.0, 0, 0)
	var gmat := StandardMaterial3D.new()
	gmat.albedo_color = Color("#fff3d0")
	gmat.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	glow.material_override = gmat
	add_child(glow)

	# قاب چوبی پنجره (گوشه‌گرد)
	var frame_mat := StandardMaterial3D.new()
	frame_mat.albedo_color = Color("#b98a5a")
	frame_mat.roughness = 0.8
	var bars := [
		[46.0, 1.0, 30.0, 24.0 + 9.5],
		[46.0, 1.0, 30.0, 24.0 - 9.5],
		[1.0, 20.0, 30.0 - 22.5, 24.0],
		[1.0, 20.0, 30.0 + 22.5, 24.0],
	]
	for b in bars:
		var bar := MeshInstance3D.new()
		bar.mesh = U.rounded_box(Vector3(b[0], b[1], 0.6), 0.14, 4)
		bar.position = Vector3(b[2], b[3], -ROOM + 0.8)
		bar.material_override = frame_mat
		add_child(bar)

# ---------- جاده، خطوط، جدول‌ها ----------
func _build_track() -> void:
	var road := MeshInstance3D.new()
	road.mesh = U.ring_mesh(28, 40, 96)
	road.position.y = 0.02
	var rmat := StandardMaterial3D.new()
	rmat.albedo_color = Color("#e9d3a9")
	rmat.roughness = 0.95
	road.material_override = rmat
	add_child(road)

	var edge_mat := StandardMaterial3D.new()
	edge_mat.albedo_color = Color.WHITE
	edge_mat.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	for r in [28.2, 39.7]:
		var edge := MeshInstance3D.new()
		edge.mesh = U.ring_mesh(r, r + 0.35, 96)
		edge.position.y = 0.035
		edge.material_override = edge_mat
		add_child(edge)

	# خط‌چین وسط پیست
	var dash_mat := StandardMaterial3D.new()
	dash_mat.albedo_color = Color.WHITE
	dash_mat.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	var dash_mesh := BoxMesh.new()
	dash_mesh.size = Vector3(2.0, 0.02, 0.35)
	for i in 60:
		var a := TAU * float(i) / 60.0
		var dash := MeshInstance3D.new()
		dash.mesh = dash_mesh
		dash.position = Vector3(sin(a) * 34.0, 0.04, cos(a) * 34.0)
		dash.rotation.y = a
		dash.material_override = dash_mat
		add_child(dash)

	# جدول قرمز-سفید (MultiMesh برای کارایی)
	var curb_mesh := U.rounded_box(Vector3(2.2, 0.55, 1.1), 0.16, 4)
	var red_mat := StandardMaterial3D.new()
	red_mat.albedo_color = Color("#d93a3a")
	red_mat.roughness = 0.7
	var white_mat := StandardMaterial3D.new()
	white_mat.albedo_color = Color("#f7f3ea")
	white_mat.roughness = 0.7
	var red_mm := _make_curb_multimesh(curb_mesh, red_mat, true)
	var white_mm := _make_curb_multimesh(curb_mesh, white_mat, false)
	add_child(red_mm)
	add_child(white_mm)

func _make_curb_multimesh(mesh: Mesh, mat: Material, odd: bool) -> MultiMeshInstance3D:
	var mm := MultiMesh.new()
	mm.transform_format = MultiMesh.TRANSFORM_3D
	mm.mesh = mesh
	mm.instance_count = 32
	var k := 0
	for i in 64:
		if (i % 2 == 1) != odd:
			continue
		var a := TAU * float(i) / 64.0
		var pos := Vector3(sin(a) * 40.9, 0.27, cos(a) * 40.9)
		mm.set_instance_transform(k, Transform3D(Basis(Vector3.UP, a), pos))
		k += 1
	var mmi := MultiMeshInstance3D.new()
	mmi.multimesh = mm
	mmi.material_override = mat
	return mmi

# ---------- دروازه‌های بلوکی ----------
func _build_gates() -> void:
	gate_mat_idle = StandardMaterial3D.new()
	gate_mat_idle.albedo_color = Color("#9aa3ad")
	gate_mat_idle.roughness = 0.6
	gate_mat_next = StandardMaterial3D.new()
	gate_mat_next.albedo_color = Color("#fbbf24")
	gate_mat_next.emission_enabled = true
	gate_mat_next.emission_color = Color("#f59e0b")
	gate_mat_next.emission_energy_multiplier = 0.7
	gate_mat_next.roughness = 0.4
	gate_mat_done = StandardMaterial3D.new()
	gate_mat_done.albedo_color = Color("#22c55e")
	gate_mat_done.emission_enabled = true
	gate_mat_done.emission_color = Color("#16a34a")
	gate_mat_done.emission_energy_multiplier = 0.45
	gate_mat_done.roughness = 0.4

	var cube_mesh := U.rounded_box(Vector3(0.7, 0.7, 0.7), 0.1, 4)
	var bar_mesh := U.rounded_box(Vector3(9.4, 0.6, 0.7), 0.14, 4)
	for k in GATE_N:
		var a := TAU * float(k) / float(GATE_N)
		var g := Node3D.new()
		var meshes: Array = []
		for r in [29.6, 38.4]:
			for s in 3:
				var cube := MeshInstance3D.new()
				cube.mesh = cube_mesh
				cube.position = Vector3(sin(a) * r, 0.37 + s * 0.72, cos(a) * r)
				cube.rotation.y = a + s * 0.3
				cube.material_override = gate_mat_idle
				g.add_child(cube)
				meshes.append(cube)
		var bar := MeshInstance3D.new()
		bar.mesh = bar_mesh
		bar.position = Vector3(sin(a) * GATE_R, 2.55, cos(a) * GATE_R)
		bar.rotation.y = a - PI / 2.0
		bar.material_override = gate_mat_idle
		g.add_child(bar)
		meshes.append(bar)
		add_child(g)
		gates.append({"a": a, "meshes": meshes})

func set_gate_states(next_idx: int) -> void:
	for i in gates.size():
		var m: StandardMaterial3D = gate_mat_next if i == next_idx else (gate_mat_done if i < next_idx else gate_mat_idle)
		for ms in gates[i]["meshes"]:
			ms.material_override = m

# ---------- مخروط‌ها ----------
func _build_cones() -> void:
	var cone_mesh := CylinderMesh.new()
	cone_mesh.bottom_radius = 0.45
	cone_mesh.top_radius = 0.03
	cone_mesh.height = 1.15
	cone_mesh.radial_segments = 14
	var cone_mat := StandardMaterial3D.new()
	cone_mat.albedo_color = Color("#ff7a1a")
	cone_mat.roughness = 0.6
	var base_mesh := U.rounded_box(Vector3(0.8, 0.12, 0.8), 0.05, 3)
	var base_mat := StandardMaterial3D.new()
	base_mat.albedo_color = Color("#22262b")
	base_mat.roughness = 0.9

	var placed := 0
	while placed < 24:
		var a := randf() * TAU
		var r := 12.0 + randf() * 118.0
		if r > 26.0 and r < 42.0:
			continue
		if r < 12.0:
			continue
		var rr := 30.0 + randf() * 8.0 if randf() < 0.35 else r
		_spawn_cone(cone_mesh, base_mesh, cone_mat, base_mat, sin(a) * rr, cos(a) * rr)
		placed += 1
	for i in 8:
		var a2 := randf() * TAU
		var rr2 := 30.0 + randf() * 8.0
		_spawn_cone(cone_mesh, base_mesh, cone_mat, base_mat, sin(a2) * rr2, cos(a2) * rr2)

func _spawn_cone(cone_mesh: Mesh, base_mesh: Mesh, cone_mat: Material, base_mat: Material, x: float, z: float) -> void:
	var g := Node3D.new()
	var cone := MeshInstance3D.new()
	cone.mesh = cone_mesh
	cone.position.y = 0.68
	cone.material_override = cone_mat
	var base := MeshInstance3D.new()
	base.mesh = base_mesh
	base.position.y = 0.06
	base.material_override = base_mat
	g.add_child(cone)
	g.add_child(base)
	g.position = Vector3(x, 0, z)
	add_child(g)
	cones.append({"node": g, "vx": 0.0, "vz": 0.0, "spin": 0.0, "hit": 0.0, "bx": x, "bz": z})

# ---------- بلوک، مدادشمعی، توپ ----------
func _build_scenery() -> void:
	var block_colors := [0xe74c3c, 0x3498db, 0x2ecc71, 0xf1c40f, 0x9b59b6, 0xe67e22]
	for i in 34:
		var a := randf() * TAU
		var r := 47.0 + randf() * 80.0
		_spawn_block_stack(sin(a) * r, cos(a) * r, block_colors)
	_spawn_crayon(58, 24, Color("#8e44ad"))
	_spawn_crayon(-52, 46, Color("#2980b9"))
	_spawn_crayon(34, -74, Color("#c0392b"))
	_spawn_crayon(-66, -38, Color("#f1c40f"))
	_spawn_ball(56, -34, Color("#e74c3c"))
	_spawn_ball(-62, -18, Color("#3498db"))
	_spawn_ball(18, 78, Color("#f1c40f"))

func _spawn_block_stack(x: float, z: float, colors: Array) -> void:
	var n := 1 + int(randf() * 4.0)
	var y := 0.0
	var s0 := 1.7 + randf() * 1.5
	for k in n:
		var s := s0 * (1.0 - k * 0.12)
		var cube := MeshInstance3D.new()
		cube.mesh = U.rounded_box(Vector3(s, s, s), minf(s * 0.14, 0.35), 4)
		cube.position = Vector3(x + (randf() - 0.5) * 0.4, y + s * 0.5, z + (randf() - 0.5) * 0.4)
		cube.rotation.y = randf() * 0.6
		var mat := StandardMaterial3D.new()
		mat.albedo_color = Color("#%06x" % colors[int(randf() * colors.size())])
		mat.roughness = 0.55
		cube.material_override = mat
		add_child(cube)
		y += s * 0.98
	obstacles.append({"x": x, "z": z, "r": s0 * 0.8, "slow": true})

func _spawn_crayon(x: float, z: float, color: Color) -> void:
	var g := Node3D.new()
	var body := MeshInstance3D.new()
	var bm := CylinderMesh.new()
	bm.top_radius = 0.55
	bm.bottom_radius = 0.55
	bm.height = 4.0
	bm.radial_segments = 14
	body.mesh = bm
	body.position.y = 2.0
	var bmat := StandardMaterial3D.new()
	bmat.albedo_color = color
	bmat.roughness = 0.6
	body.material_override = bmat
	var tip := MeshInstance3D.new()
	var tm := CylinderMesh.new()
	tm.bottom_radius = 0.55
	tm.top_radius = 0.0
	tm.height = 1.3
	tm.radial_segments = 14
	tip.mesh = tm
	tip.position.y = 4.65
	var tmat := StandardMaterial3D.new()
	tmat.albedo_color = Color("#f7f3ea")
	tmat.roughness = 0.6
	tip.material_override = tmat
	var band := MeshInstance3D.new()
	var bm2 := CylinderMesh.new()
	bm2.top_radius = 0.58
	bm2.bottom_radius = 0.58
	bm2.height = 1.4
	band.mesh = bm2
	band.position.y = 1.6
	var bandmat := StandardMaterial3D.new()
	bandmat.albedo_color = Color("#f7f3ea")
	bandmat.roughness = 0.7
	band.material_override = bandmat
	g.add_child(body)
	g.add_child(tip)
	g.add_child(band)
	g.position = Vector3(x, 0, z)
	g.rotation.z = (randf() - 0.5) * 0.1
	add_child(g)
	obstacles.append({"x": x, "z": z, "r": 1.1})

func _spawn_ball(x: float, z: float, color: Color) -> void:
	var ball := MeshInstance3D.new()
	var bm := SphereMesh.new()
	bm.radius = 2.4
	bm.height = 4.8
	bm.radial_segments = 22
	bm.rings = 16
	ball.mesh = bm
	ball.position = Vector3(x, 2.4, z)
	var mat := StandardMaterial3D.new()
	mat.albedo_color = color
	mat.roughness = 0.35
	ball.material_override = mat
	add_child(ball)
	obstacles.append({"x": x, "z": z, "r": 2.6})

# ---------- قلعهٔ بلوکی با پل ----------
func _build_castle() -> void:
	var a := PI + PI / 6.0
	var sin_a := sin(a)
	var cos_a := cos(a)
	for r in [25.5, 42.5]:
		var tower := Node3D.new()
		for i in 3:
			var cube := MeshInstance3D.new()
			cube.mesh = U.rounded_box(Vector3(3.4, 2.2, 3.4), 0.3, 4)
			cube.position.y = 1.1 + i * 2.2
			cube.rotation.y = i * 0.2
			var mat := StandardMaterial3D.new()
			mat.albedo_color = Color("#3498db") if r < 30.0 else Color("#2ecc71")
			mat.roughness = 0.55
			cube.material_override = mat
			tower.add_child(cube)
		var roof := MeshInstance3D.new()
		var rm := CylinderMesh.new()
		rm.bottom_radius = 2.6
		rm.top_radius = 0.0
		rm.height = 2.4
		rm.radial_segments = 4
		roof.mesh = rm
		roof.position.y = 7.6
		roof.rotation.y = PI / 4.0
		var rmat := StandardMaterial3D.new()
		rmat.albedo_color = Color("#d93a3a")
		rmat.roughness = 0.6
		roof.material_override = rmat
		tower.add_child(roof)
		tower.position = Vector3(sin_a * r, 0, cos_a * r)
		tower.rotation.y = a
		add_child(tower)
		obstacles.append({"x": sin_a * r, "z": cos_a * r, "r": 2.6})

	var bridge := Node3D.new()
	var deck := MeshInstance3D.new()
	deck.mesh = U.rounded_box(Vector3(4.6, 1.6, 17.5), 0.24, 4)
	deck.position.y = 6.4
	var dmat := StandardMaterial3D.new()
	dmat.albedo_color = Color("#27ae60")
	dmat.roughness = 0.55
	deck.material_override = dmat
	bridge.add_child(deck)
	for i in [-1, 1]:
		var batt := MeshInstance3D.new()
		batt.mesh = U.rounded_box(Vector3(4.6, 0.9, 3.2), 0.16, 4)
		batt.position = Vector3(0, 7.6, i * 6.5)
		var bmat := StandardMaterial3D.new()
		bmat.albedo_color = Color("#f1c40f")
		bmat.roughness = 0.55
		batt.material_override = bmat
		bridge.add_child(batt)
	bridge.position = Vector3(sin_a * 34, 0, cos_a * 34)
	bridge.rotation.y = a
	add_child(bridge)

# ---------- فرش گاراژ (وسط میدان) ----------
func _build_rug() -> void:
	for d in [[7.0, 0x9e2b25, 0.05], [5.6, 0xf5e6c8, 0.06], [4.2, 0x2c6fbb, 0.07], [2.6, 0x9e2b25, 0.08]]:
		var disc := MeshInstance3D.new()
		var cm := CylinderMesh.new()
		cm.top_radius = d[0]
		cm.bottom_radius = d[0]
		cm.height = 0.02
		cm.radial_segments = 48
		disc.mesh = cm
		disc.position.y = d[2]
		var mat := StandardMaterial3D.new()
		mat.albedo_color = Color("#%06x" % d[1])
		mat.roughness = 0.85
		disc.material_override = mat
		add_child(disc)
