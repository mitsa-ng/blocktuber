package io.github.mitsang.blocktuberhud.client;

import io.github.mitsang.blocktuberhud.ModelPose;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Matrix3f;
import org.joml.Vector3f;

/** The pose to force on each render state the HUD draws; keyed by the state object (identity), weakly, as the GUI renders it after the frame's extraction. */
public final class PoseOverride {
	private static final Map<Object, ModelPose> POSES = new WeakHashMap<>();

	public static void set(Object renderState, ModelPose pose) {
		POSES.put(renderState, pose);
	}

	/** Called after vanilla's HumanoidModel.setupAnim; sleeves, pants and hat are children of these parts and follow. */
	public static void apply(Object renderState, HumanoidModel<?> m) {
		ModelPose p = POSES.get(renderState);
		if (p == null) return;
		m.head.xRot = p.headX();
		m.head.yRot = p.headY();
		m.head.zRot = p.headZ();
		m.leftArm.xRot = p.armLX();
		m.leftArm.yRot = 0;
		m.leftArm.zRot = p.armLZ();
		m.rightArm.xRot = p.armRX();
		m.rightArm.yRot = 0;
		m.rightArm.zRot = p.armRZ();
		m.leftLeg.xRot = p.legLX();
		m.rightLeg.xRot = p.legRX();
		if (p.bodyY() == 0 && p.bodyZ() == 0) return;
		// BlockTuber's body carries the head and arms and pivots at the hips; here they are siblings, so each one is turned around the hips
		Matrix3f tilt = new Matrix3f().rotateY(p.bodyY()).rotateZ(p.bodyZ());
		float hips = m.leftLeg.y;
		for (ModelPart part : new ModelPart[] {m.body, m.head, m.leftArm, m.rightArm}) {
			Vector3f pos = tilt.transform(new Vector3f(part.x, part.y - hips, part.z));
			part.setPos(pos.x, pos.y + hips, pos.z);
			Vector3f a = new Matrix3f(tilt).rotateZYX(part.zRot, part.yRot, part.xRot).getEulerAnglesZYX(new Vector3f());
			part.setRotation(a.x, a.y, a.z);
		}
	}
}
