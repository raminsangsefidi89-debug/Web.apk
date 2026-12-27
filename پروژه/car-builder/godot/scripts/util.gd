class_name U
extends RefCounted
# ---------- ابزارهای عمومی بازی ماشین‌ساز ۳D (نسخهٔ Godot) ----------

const DIGITS := "۰۱۲۳۴۵۶۷۸۹"

# تبدیل اعداد به فارسی
static func fa(v) -> String:
	var s := str(v)
	var out := ""
	for i in s.length():
		var d := DIGITS.find(s[i])
		out += DIGITS[d] if d >= 0 else s[i]
	return out

static func fa1(v: float) -> String:
	return fa(str(snappedf(v, 0.1)).replace(".0", "."))

# ---------- هندسه: جعبهٔ گوشه‌گرد (مثل اسباب‌بازی پلاستیکی) ----------
static func rounded_box(size: Vector3, radius: float, grid: int = 5) -> ArrayMesh:
	var h := size * 0.5
	radius = minf(radius, minf(h.x, minf(h.y, h.z)))
	var inner := h - Vector3(radius, radius, radius)
	var verts := PackedVector3Array()
	var norms := PackedVector3Array()
	var idx := PackedInt32Array()
	# هر وجه: [نرمال، تانژانت، بیتانژانت] با t × b = n (گردش خارجی)
	var faces := [
		[Vector3(1, 0, 0), Vector3(0, 0, -1), Vector3(0, 1, 0)],
		[Vector3(-1, 0, 0), Vector3(0, 0, 1), Vector3(0, 1, 0)],
		[Vector3(0, 1, 0), Vector3(1, 0, 0), Vector3(0, 0, -1)],
		[Vector3(0, -1, 0), Vector3(1, 0, 0), Vector3(0, 0, 1)],
		[Vector3(0, 0, 1), Vector3(1, 0, 0), Vector3(0, 1, 0)],
		[Vector3(0, 0, -1), Vector3(-1, 0, 0), Vector3(0, 1, 0)],
	]
	for f in faces:
		var n: Vector3 = f[0]
		var t: Vector3 = f[1]
		var b: Vector3 = f[2]
		var ht := absf(h.dot(t))
		var hb := absf(h.dot(b))
		var hn := absf(h.dot(n))
		var base := verts.size()
		for iy in grid + 1:
			for ix in grid + 1:
				var u := float(ix) / grid * 2.0 - 1.0
				var v := float(iy) / grid * 2.0 - 1.0
				var p := n * hn + t * (u * ht) + b * (v * hb)
				var q := Vector3(
					clampf(p.x, -inner.x, inner.x),
					clampf(p.y, -inner.y, inner.y),
					clampf(p.z, -inner.z, inner.z))
				var d := p - q
				var nn := d.normalized() if d.length_squared() > 1e-12 else n
				verts.append(q + nn * radius)
				norms.append(nn)
		for iy in grid:
			for ix in grid:
				var a := base + iy * (grid + 1) + ix
				var a1 := a + 1
				var a2 := a + grid + 1
				var a3 := a2 + 1
				idx.append(a)
				idx.append(a1)
				idx.append(a3)
				idx.append(a)
				idx.append(a3)
				idx.append(a2)
	var arrays := []
	arrays.resize(Mesh.ARRAY_MAX)
	arrays[Mesh.ARRAY_VERTEX] = verts
	arrays[Mesh.ARRAY_NORMAL] = norms
	arrays[Mesh.ARRAY_INDEX] = idx
	var m := ArrayMesh.new()
	m.add_surface_from_arrays(Mesh.PRIMITIVE_TRIANGLES, arrays)
	return m

# ---------- حلقهٔ صاف (جادهٔ مسابقه) در صفحهٔ XZ، نرمال +Y ----------
static func ring_mesh(r0: float, r1: float, segs: int = 96) -> ArrayMesh:
	var verts := PackedVector3Array()
	var norms := PackedVector3Array()
	var idx := PackedInt32Array()
	for i in segs + 1:
		var a := TAU * float(i) / segs
		var c := cos(a)
		var s := sin(a)
		verts.append(Vector3(c * r0, 0, s * r0))
		norms.append(Vector3.UP)
		verts.append(Vector3(c * r1, 0, s * r1))
		norms.append(Vector3.UP)
	for i in segs:
		var i0 := i * 2
		# (داخلی_i، خارجی_i+1، خارجی_i) — نرمال +Y
		idx.append_array([i0, i0 + 3, i0 + 1])
		idx.append_array([i0, i0 + 2, i0 + 3])
	var arrays := []
	arrays.resize(Mesh.ARRAY_MAX)
	arrays[Mesh.ARRAY_VERTEX] = verts
	arrays[Mesh.ARRAY_NORMAL] = norms
	arrays[Mesh.ARRAY_INDEX] = idx
	var m := ArrayMesh.new()
	m.add_surface_from_arrays(Mesh.PRIMITIVE_TRIANGLES, arrays)
	return m

# ---------- رستری‌سازی مثلث (برای الگوهای بافت) ----------
static func fill_tri(img: Image, a: Vector2, b: Vector2, c: Vector2, col: Color) -> void:
	var minx := int(minf(a.x, minf(b.x, c.x)))
	var maxx := int(maxf(a.x, maxf(b.x, c.x)))
	var miny := int(minf(a.y, minf(b.y, c.y)))
	var maxy := int(maxf(a.y, maxf(b.y, c.y)))
	var d := (b.y - c.y) * (a.x - c.x) + (c.x - b.x) * (a.y - c.y)
	if absf(d) < 0.0001:
		return
	for y in range(maxi(miny, 0), mini(maxy + 1, img.get_height())):
		for x in range(maxi(minx, 0), mini(maxx + 1, img.get_width())):
			var w0 := ((b.y - c.y) * (x - c.x) + (c.x - b.x) * (y - c.y)) / d
			var w1 := ((c.y - a.y) * (x - c.x) + (a.x - c.x) * (y - c.y)) / d
			var w2 := 1.0 - w0 - w1
			if w0 >= 0.0 and w1 >= 0.0 and w2 >= 0.0:
				img.set_pixel(x, y, col)

# ---------- صداها ----------
static func _wav(data: PackedByteArray, rate: int, loop: bool) -> AudioStreamWAV:
	var w := AudioStreamWAV.new()
	w.format = AudioStreamWAV.FORMAT_16_BITS
	w.mix_rate = rate
	w.stereo = false
	w.data = data
	if loop:
		w.loop_mode = AudioStreamWAV.LOOP_FORWARD
		w.loop_begin = 0
		w.loop_end = data.size() / 2
	return w

# بوق کوتاه با محوشدگی
static func make_beep(freq: float, dur: float, vol: float = 0.25) -> AudioStreamWAV:
	var rate := 22050
	var n := int(rate * dur)
	var bytes := PackedByteArray()
	bytes.resize(n * 2)
	for i in n:
		var t := float(i) / rate
		var env := 1.0 - float(i) / n
		var s := sin(TAU * freq * t) * 0.7 + sin(TAU * freq * 2.0 * t) * 0.3
		bytes.encode_s16(i * 2, int(clampf(s * env * vol, -1.0, 1.0) * 32767.0))
	return _wav(bytes, rate, false)

# حلقهٔ موتور اره‌ای (با pitch_scale سرعت موتور را تغییر می‌دهد)
static func make_engine_loop() -> AudioStreamWAV:
	var rate := 22050
	var n := int(rate * 0.15)
	var bytes := PackedByteArray()
	bytes.resize(n * 2)
	for i in n:
		var t := float(i) / rate
		var ph := fmod(t * 48.0, 1.0)           # اره‌ای پایه ۴۸ هرتز
		var saw := ph * 2.0 - 1.0
		var body := sin(TAU * 48.0 * t) * 0.6 + saw * 0.4
		bytes.encode_s16(i * 2, int(clampf(body * 0.5, -1.0, 1.0) * 32767.0))
	return _wav(bytes, rate, true)

# ---------- بافت‌های اتاق (پورت از نسخهٔ وب) ----------
static func wood_floor_texture() -> ImageTexture:
	var img := Image.create(512, 512, false, Image.FORMAT_RGBA8)
	for row in 8:
		var y := row * 64
		var l := 58.0 + randf_range(-5.0, 5.0)
		var col := Color.from_hsv(32.0 / 360.0, 0.46, l / 100.0)
		img.fill_rect(Rect2i(0, y, 512, 64), col)
		img.fill_rect(Rect2i(0, y, 512, 3), Color(0.35, 0.235, 0.118, 0.55))
		var sx := int(fposmod(row * 173.0 + 61.0, 448.0)) + 32
		img.fill_rect(Rect2i(sx, y, 3, 64), Color(0.35, 0.235, 0.118, 0.55))
		for i in 26:
			var gy := y + 4.0 + randf() * 56.0
			var c := Color(randf_range(0.39, 0.63), randf_range(0.27, 0.43), 0.12, 0.16)
			var x := 0.0
			while x < 512.0:
				var ny := gy + sin(x * 0.03 + row) * 3.0
				img.set_pixel(clampi(int(x), 0, 511), clampi(int(ny), 0, 511), c)
				x += 1.5
	var t := ImageTexture.create_from_image(img)
	return t

static func wallpaper_texture() -> ImageTexture:
	var img := Image.create(256, 512, false, Image.FORMAT_RGBA8)
	for x in range(0, 256, 64):
		var col := Color("#cdd9e5") if (x / 64) % 2 == 0 else Color("#b9c7d6")
		img.fill_rect(Rect2i(x, 0, 64, 512), col)
	var gold := Color("#f2c94c")
	for i in 16:
		var cx := float((i * 97 + 40) % 256)
		var cy := float((i * 173 + 70) % 512)
		var r := 7.0
		for k in 10:
			var rr := r if k % 2 == 1 else r * 0.45
			var rr2 := r if (k + 1) % 2 == 1 else r * 0.45
			var a1 := -PI / 2.0 + k * PI / 5.0
			var a2 := -PI / 2.0 + (k + 1) * PI / 5.0
			var p0 := Vector2(cx, cy)
			var p1 := Vector2(cx + cos(a1) * rr, cy + sin(a1) * rr)
			var p2 := Vector2(cx + cos(a2) * rr2, cy + sin(a2) * rr2)
			fill_tri(img, p0, p1, p2, gold)
	var t := ImageTexture.create_from_image(img)
	return t
