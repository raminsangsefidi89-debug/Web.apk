class_name CarRig
extends RefCounted
# ---------- مدل ماشین: لود GLB، تقسیم چرخ‌ها، رنگ‌آمیزی، ساخت نهایی ----------
# پورت دقیق از نسخهٔ وب (three.js) به Godot

const MODEL_FLIP := false

const MODES := {
	"normal": {"label": "معمولی", "speed": 0.70, "accel": 0.70, "grip": 0.75, "lift": 0.0, "squash": 1.0},
	"sport": {"label": "اسپرت", "speed": 0.95, "accel": 0.90, "grip": 0.82, "lift": -0.04, "squash": 0.93},
	"offroad": {"label": "آفرود", "speed": 0.55, "accel": 0.62, "grip": 0.95, "lift": 0.14, "squash": 1.0},
}
const SIZES := {
	"std": {"label": "استاندارد", "speed": 1.0, "accel": 1.0, "grip": 1.0, "ws": 1.0},
	"sport": {"label": "کوچک اسپرت", "speed": 1.15, "accel": 1.12, "grip": 1.06, "ws": 0.85},
	"offroad": {"label": "بزرگ آفرود", "speed": 0.9, "accel": 0.95, "grip": 1.1, "ws": 1.35},
}
const COLORS := ["#e63946", "#f4a261", "#2a9d8f", "#38bdf8", "#a78bfa",
	"#f8fafc", "#1f2937", "#fbbf24", "#ec4899", "#65a30d"]

# ---------- قالب ایستا (یک بار ساخته می‌شود) ----------
static var _template: Node3D = null
static var _wheel_r: float = 0.42
static var _paint: BaseMaterial3D = null
static var _orig_img: Image = null
static var _green_off: PackedInt32Array = PackedInt32Array()
static var _green_k: PackedFloat32Array = PackedFloat32Array()

static func is_loaded() -> bool:
	return _template != null

# ---------- نرمال‌سازی و bake (پورت loadCarModel) ----------
static func load_template() -> bool:
	var packed: PackedScene = load("res://models/ToyCar.glb")
	if packed == null:
		return false
	var root := packed.instantiate() as Node3D
	if root == null:
		return false

	# حذف دوربین‌های داخل مدل
	var junk: Array = []
	_collect(root, junk, Camera3D)
	for n in junk:
		var p: Node = n.get_parent()
		if p:
			p.remove_child(n)
			n.free()

	# شیشهٔ سبک برای موبایل
	for m in _meshes(root):
		if m.name == "Glass":
			var gm := StandardMaterial3D.new()
			gm.albedo_color = Color("#bfe9d6", 0.5)
			gm.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
			gm.roughness = 0.06
			gm.metalness = 0.0
			m.material_override = gm

	# نرمال‌سازی: طول ۴.۴ واحد، وسط صفر، کف صفر
	var box := _tree_aabb(root)
	var size := box.size
	var k := 4.4 / maxf(size.z, 0.001)
	root.scale = root.scale * k
	box = _tree_aabb(root)
	var center := box.get_center()
	root.position.x -= center.x
	root.position.y -= box.position.y
	root.position.z -= center.z

	# bake همهٔ مدل‌ها در فضای ریشه
	var baked := Node3D.new()
	baked.name = "baked"
	var body_mi: MeshInstance3D = null
	for m in _meshes(root):
		if m.mesh == null:
			continue
		var xf: Transform3D = _xform(root, m)
		var nxf: Basis = xf.basis.inverse().transposed()
		var new_mesh := ArrayMesh.new()
		for s in m.mesh.get_surface_count():
			var arr: Array = m.mesh.surface_get_arrays(s)
			var verts: PackedVector3Array = arr[Mesh.ARRAY_VERTEX]
			var norms: PackedVector3Array = arr[Mesh.ARRAY_NORMAL]
			for i in verts.size():
				verts[i] = xf * verts[i]
				var nn: Vector3 = nxf * norms[i]
				norms[i] = nn.normalized()
			arr[Mesh.ARRAY_VERTEX] = verts
			arr[Mesh.ARRAY_NORMAL] = norms
			new_mesh.add_surface_from_arrays(Mesh.PRIMITIVE_TRIANGLES, arr)
			var smat: Material = m.mesh.surface_get_material(s)
			if smat and smat.resource_name == "ToyCar":
				_paint = smat
			new_mesh.surface_set_material(new_mesh.get_surface_count() - 1, smat)
		var bm := MeshInstance3D.new()
		bm.name = m.name
		bm.mesh = new_mesh
		if m.material_override:
			bm.material_override = m.material_override
		baked.add_child(bm)
		if m.name == "ToyCar":
			body_mi = bm
	root.free()
	if body_mi == null:
		push_error("ToyCar mesh not found")
		return false

	# جدا کردن چرخ‌ها
	var split := _split_wheels(body_mi)
	if not split.is_empty():
		body_mi.mesh = split["body"]
		for i in 4:
			var wg: ArrayMesh = split["wheels"][i]
			if wg == null:
				continue
			var aabb := wg.get_aabb()
			var c := aabb.get_center()
			# هندسه را به مرکز می‌آوریم
			var arr2 := wg.surface_get_arrays(0)
			var verts2: PackedVector3Array = arr2[Mesh.ARRAY_VERTEX]
			for j in verts2.size():
				verts2[j] -= c
			arr2[Mesh.ARRAY_VERTEX] = verts2
			var wc := ArrayMesh.new()
			wc.add_surface_from_arrays(Mesh.PRIMITIVE_TRIANGLES, arr2)
			wc.surface_set_material(0, wg.surface_get_material(0))
			var wheel_mi := MeshInstance3D.new()
			wheel_mi.mesh = wc
			var spin := Node3D.new()
			spin.name = "spin%d" % i
			spin.add_child(wheel_mi)
			var steer := Node3D.new()
			steer.name = "steer%d" % i
			steer.position = c
			steer.add_child(spin)
			baked.add_child(steer)
		var any_wg: ArrayMesh = null
		for i in 4:
			if split["wheels"][i] != null:
				any_wg = split["wheels"][i]
				break
		if any_wg:
			var wb := any_wg.get_aabb()
			var d := wb.size
			_wheel_r = maxf(d.x, maxf(d.y, d.z)) * 0.5

	_template = baked
	_capture_paint()
	return true

# ---------- تقسیم چرخ‌ها با جزیرهٔ UV (پورت splitWheels) ----------
static func _split_wheels(body_mi: MeshInstance3D) -> Dictionary:
	var mesh := body_mi.mesh as ArrayMesh
	if mesh == null or mesh.get_surface_count() == 0:
		return {}
	var arr := mesh.surface_get_arrays(0)
	var pos: PackedVector3Array = arr[Mesh.ARRAY_VERTEX]
	var nor: PackedVector3Array = arr[Mesh.ARRAY_NORMAL]
	var uvs: PackedVector2Array = arr[Mesh.ARRAY_TEX_UV]
	var idx: PackedInt32Array = arr[Mesh.ARRAY_INDEX]
	if uvs.is_empty() or idx.is_empty():
		return {}
	var is_w := func(i: int) -> bool:
		return uvs[i].x < 0.25 and uvs[i].y < 0.25

	# آیا مثلث‌ها کاملاً داخل یا کاملاً بیرون جزیره‌اند؟
	var partial := 0
	var t := 0
	while t < idx.size():
		var n := 0
		for j in 3:
			if is_w.call(idx[t + j]):
				n += 1
		if n > 0 and n < 3:
			partial += 1
		t += 3
	if partial > 30:
		return {}

	var slot_of := func(i: int) -> int:
		var x := pos[i].x
		var z := pos[i].z
		return (0 if z > 0.0 else 2) + (1 if x > 0.0 else 0)

	var tris: Array = [[], [], [], []]
	var body_idx := PackedInt32Array()
	t = 0
	while t < idx.size():
		var a := idx[t]
		var b := idx[t + 1]
		var c := idx[t + 2]
		var n := 0
		if is_w.call(a):
			n += 1
		if is_w.call(b):
			n += 1
		if is_w.call(c):
			n += 1
		if n == 0:
			body_idx.append_array([a, b, c])
		elif n == 3:
			tris[slot_of.call(a)].append_array([a, b, c])
		else:
			body_idx.append_array([a, b, c])
		t += 3

	var mk_geom := func(tri_list: PackedInt32Array) -> ArrayMesh:
		var map := {}
		var P := PackedVector3Array()
		var N := PackedVector3Array()
		var U := PackedVector2Array()
		var I := PackedInt32Array()
		for v in tri_list:
			var ni: int = map.get(v, -1)
			if ni < 0:
				ni = map.size()
				map[v] = ni
				P.append(pos[v])
				N.append(nor[v])
				U.append(uvs[v])
			I.append(ni)
		var g := ArrayMesh.new()
		var a2 := []
		a2.resize(Mesh.ARRAY_MAX)
		a2[Mesh.ARRAY_VERTEX] = P
		a2[Mesh.ARRAY_NORMAL] = N
		a2[Mesh.ARRAY_TEX_UV] = U
		a2[Mesh.ARRAY_INDEX] = I
		g.add_surface_from_arrays(Mesh.PRIMITIVE_TRIANGLES, a2)
		g.surface_set_material(0, mesh.surface_get_material(0))
		return g

	# بازسازی هندسهٔ بدنه بدون مثلث‌های چرخ
	var body_arr := []
	body_arr.resize(Mesh.ARRAY_MAX)
	body_arr[Mesh.ARRAY_VERTEX] = pos
	body_arr[Mesh.ARRAY_NORMAL] = nor
	body_arr[Mesh.ARRAY_TEX_UV] = uvs
	body_arr[Mesh.ARRAY_INDEX] = body_idx
	var body_mesh := ArrayMesh.new()
	body_mesh.add_surface_from_arrays(Mesh.PRIMITIVE_TRIANGLES, body_arr)
	body_mesh.surface_set_material(0, mesh.surface_get_material(0))

	var wheel_geos: Array = []
	for i in 4:
		var tl: PackedInt32Array = tris[i]
		wheel_geos.append(mk_geom.call(tl) if tl.size() >= 9 else null)
	return {"body": body_mesh, "wheels": wheel_geos}

# ---------- رنگ‌آمیزی (پورت hueShiftBody + شاداب‌سازی) ----------
static func _capture_paint() -> void:
	if _paint == null:
		return
	var tex := _paint.albedo_texture
	if tex == null:
		return
	var img := tex.get_image()
	if img == null:
		return
	# بافت ممکن است ETC2/ASTC (فشرده) باشد — ابتدا باز کن
	if img.is_compressed():
		if img.decompress() != OK:
			push_warning("ToyCar texture decompress failed — recolor disabled")
			return
	if img.get_format() != Image.FORMAT_RGBA8:
		img.convert(Image.FORMAT_RGBA8)
	_orig_img = img
	# کش پیکسل‌های سبز (مبنای رنگ‌آمیزی) برای سرعت
	var data := img.get_data()
	var w := img.get_width()
	var h := img.get_height()
	var off := PackedInt32Array()
	var sum_l := 0.0
	var cnt := 0
	var i := 0
	var total := w * h
	while i < total:
		var p := i * 4
		var r := data[p]
		var g := data[p + 1]
		var b := data[p + 2]
		if g > r and g > b and g > 55:
			off.append(p)
			sum_l += 0.3 * r + 0.6 * g + 0.1 * b
			cnt += 1
		i += 1
	if cnt == 0:
		return
	var l_ref := sum_l / cnt if cnt > 0 else 120.0
	if l_ref <= 0.0:
		l_ref = 120.0
	var k_arr := PackedFloat32Array()
	k_arr.resize(off.size())
	for j in off.size():
		var p2 := off[j]
		var l := 0.3 * data[p2] + 0.6 * data[p2 + 1] + 0.1 * data[p2 + 2]
		k_arr[j] = l / l_ref
	_green_off = off
	_green_k = k_arr

static func recolor(hex: String) -> void:
	if _paint == null or _orig_img == null or _green_off.is_empty():
		return
	var col := Color(hex)
	var tr := col.r * 255.0
	var tg := col.g * 255.0
	var tb := col.b * 255.0
	# شاداب‌سازی رنگ: اشباع بیشتر تا ماشین «زنده» به نظر برسد
	var l0 := 0.3 * tr + 0.6 * tg + 0.1 * tb
	var sat := 1.3
	tr = clampf(l0 + (tr - l0) * sat, 0.0, 255.0)
	tg = clampf(l0 + (tg - l0) * sat, 0.0, 255.0)
	tb = clampf(l0 + (tb - l0) * sat, 0.0, 255.0)

	var img := _orig_img.duplicate() as Image
	var data := img.get_data()
	for j in _green_off.size():
		var p := _green_off[j]
		var k := _green_k[j]
		data[p] = int(minf(255.0, tr * k))
		data[p + 1] = int(minf(255.0, tg * k))
		data[p + 2] = int(minf(255.0, tb * k))
	# فقط بایت‌های میپ سطح صفر (اگر میپ اضافه دارد، بریده شود)
	var need := _orig_img.get_width() * _orig_img.get_height() * 4
	if data.size() > need:
		data = data.slice(0, need)
	img.set_data(_orig_img.get_width(), _orig_img.get_height(), false, Image.FORMAT_RGBA8, data)
	_paint.albedo_texture = ImageTexture.create_from_image(img)

# ---------- ساخت نهایی ماشین (پورت buildCar) ----------
static func build(cfg: Dictionary) -> Dictionary:
	var g := Node3D.new()
	g.name = "carGroup"
	var wheels: Array = []
	var pivots: Array = []
	var visual := Node3D.new()
	visual.name = "visual"

	if _template != null:
		var content := _template.duplicate(true) as Node3D
		var m: Dictionary = MODES.get(cfg.get("mode", "normal"), MODES["normal"])
		var s: Dictionary = SIZES.get(cfg.get("wheels", "std"), SIZES["std"])
		visual.scale.y = m["squash"]
		visual.position.y = m["lift"] + _wheel_r * (s["ws"] - 1.0)
		if MODEL_FLIP:
			visual.rotation.y = PI
		visual.add_child(content)
		for n in _all(content):
			if n is Node3D and String(n.name).begins_with("spin"):
				wheels.append(n)
			if n.name == "steer0" or n.name == "steer1":
				pivots.append(n)
		for p in pivots:
			(p as Node3D).scale = Vector3.ONE * s["ws"]
	else:
		# ماشین پشتیبان (جعبه‌ای) اگر مدل لود نشود
		var body := MeshInstance3D.new()
		body.mesh = U.rounded_box(Vector3(2, 0.8, 4.4), 0.2, 5)
		body.position.y = 0.8
		var bmat := StandardMaterial3D.new()
		bmat.albedo_color = Color(cfg.get("color", "#e63946"))
		bmat.metalness = 0.35
		bmat.roughness = 0.45
		body.material_override = bmat
		visual.add_child(body)

	g.add_child(visual)

	# بال عقب
	if cfg.get("spoiler", false):
		var smat := StandardMaterial3D.new()
		smat.albedo_color = Color("#22262b")
		smat.roughness = 0.7
		for sx in [-1.0, 1.0]:
			var strut := MeshInstance3D.new()
			strut.mesh = U.rounded_box(Vector3(0.1, 0.4, 0.14), 0.045, 3)
			strut.position = Vector3(sx * 0.7, 1.05, -1.95)
			strut.material_override = smat
			g.add_child(strut)
		var wing := MeshInstance3D.new()
		wing.mesh = U.rounded_box(Vector3(1.9, 0.1, 0.55), 0.045, 3)
		wing.position = Vector3(0, 1.3, -1.95)
		wing.material_override = smat
		g.add_child(wing)

	# سایه‌کاذب زیر ماشین
	var blob := MeshInstance3D.new()
	var bm2 := CylinderMesh.new()
	bm2.top_radius = 2.7
	bm2.bottom_radius = 2.7
	bm2.height = 0.01
	bm2.radial_segments = 24
	blob.mesh = bm2
	blob.position.y = 0.09
	var blob_mat := StandardMaterial3D.new()
	blob_mat.albedo_color = Color(0, 0, 0, 0.18)
	blob_mat.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	blob_mat.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	blob.material_override = blob_mat
	g.add_child(blob)

	return {"node": g, "visual": visual, "wheels": wheels, "pivots": pivots}

# ---------- کمکی‌ها ----------
# زنجیرهٔ transform محلی → جهانی بدون نیاز به tree (دسترسی global بیرون از tree خطا می‌دهد)
static func _xform(root: Node3D, n: Node3D) -> Transform3D:
	var parts: Array = []
	var cur: Node = n
	while cur != null and cur != root:
		parts.push_front(cur)
		cur = cur.get_parent()
	var xf: Transform3D = root.transform
	for p in parts:
		if p is Node3D:
			xf = xf * (p as Node3D).transform
	return xf

static func _collect(n: Node, out: Array, type) -> void:
	for c in n.get_children():
		if is_instance_of(c, type):
			out.append(c)
		_collect(c, out, type)

static func _meshes(n: Node) -> Array:
	var out: Array = []
	_collect(n, out, MeshInstance3D)
	return out

static func _all(n: Node) -> Array:
	var out: Array = []
	_collect(n, out, Node3D)
	return out

static func _tree_aabb(n: Node3D) -> AABB:
	var first := true
	var result := AABB()
	for m in _meshes(n):
		var a: AABB = _xform(n, m) * (m as MeshInstance3D).get_aabb()
		if first:
			result = a
			first = false
		else:
			result = result.merge(a)
	if first:
		result = AABB(Vector3.ZERO, Vector3.ONE)
	return result
