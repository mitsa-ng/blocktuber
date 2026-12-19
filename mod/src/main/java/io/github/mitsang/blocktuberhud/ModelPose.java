package io.github.mitsang.blocktuberhud;

import io.github.mitsang.blocktuberhud.TrackingMessage.Rig;

/** Part rotations in radians for Minecraft's HumanoidModel (xRot, yRot, zRot of head, arms and legs; yRot and zRot of the body tilt), converted from a BlockTuber rig. */
public record ModelPose(float bodyY, float bodyZ, float headX, float headY, float headZ, float armLX, float armLZ, float armRX, float armRZ, float legLX, float legRX) {
	public static ModelPose of(Rig r) {
		// x: both say negative swings forward. Minecraft's arm zRot is positive for the right arm raised outward, BlockTuber's armR.z is negative, so z flips.
		return new ModelPose(HEAD_YAW_SIGN * r.bodyYaw(), HEAD_ROLL_SIGN * r.bodyRoll(), r.headPitch(), HEAD_YAW_SIGN * r.headYaw(), HEAD_ROLL_SIGN * r.headRoll(),
			r.armLX(), -r.armLZ(), r.armRX(), -r.armRZ(), r.legLX(), r.legRX());
	}

	static final float HEAD_YAW_SIGN = -1, HEAD_ROLL_SIGN = -1;
}
