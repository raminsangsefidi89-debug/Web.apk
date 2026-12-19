extends Node3D
# ---------- فاز ۱: دودکشی/تست لوله‌کشی Godot ----------
# صحنهٔ تستی کوچک: جعبه + زمین + دوربین + نور سایه‌دار + لود مدل ماشین

func _ready() -> void:
	print("GODOT_SMOKE_OK")

	var floor_mesh := MeshInstance3D.new()
	var fm := BoxMesh.new()
	fm.size = Vector3(40, 1, 40)
	floor_mesh.mesh = fm
	floor_mesh.position.y = -0.5
	floor_mesh.receive_shadow = true
	add_child(floor_mesh)

	var box := MeshInstance3D.new()
	var bm := BoxMesh.new()
	bm.size = Vector3(2, 1, 4)
	box.mesh = bm
	box.position.y = 0.5
	box.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_ON
	add_child(box)

	var cam := Camera3D.new()
	cam.position = Vector3(0, 5, 10)
	add_child(cam)
	cam.look_at(Vector3.ZERO)

	var sun := DirectionalLight3D.new()
	sun.rotation_degrees = Vector3(-50, 30, 0)
	sun.shadow_enabled = true
	add_child(sun)

	# تست لود مدل ماشین (GLB)
	if ResourceLoader.exists("res://models/ToyCar.glb"):
		var packed = load("res://models/ToyCar.glb")
		if packed is PackedScene:
			var car = packed.instantiate()
			car.position = Vector3(3, 0, 0)
			add_child(car)
			print("GODOT_GLB_OK")
		else:
			print("GODOT_GLB_FAIL")
	else:
		print("GODOT_GLB_MISSING")
