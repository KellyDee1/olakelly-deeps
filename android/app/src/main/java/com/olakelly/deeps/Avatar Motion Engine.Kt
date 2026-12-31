package com.olakelly.deeps

import kotlin.math.abs

data class AvatarMotionState(
    val leftEyeOpen: Float = 1f,
    val rightEyeOpen: Float = 1f,
    val mouthOpen: Float = 0f,
    val smile: Float = 0f,
    val headYaw: Float = 0f,
    val headPitch: Float = 0f,
    val headRoll: Float = 0f,
    val isBlinking: Boolean = false,
    val blinkDetected: Boolean = false,
    val blinkCount: Int = 0
)

class AvatarMotionEngine(
    private val smoothing: Float = 0.28f
) {

    private var currentState = AvatarMotionState()

    private var previousEyesOpen = true
    private var totalBlinks = 0

    private fun smooth(
        previous: Float,
        next: Float
    ): Float {
        return previous +
            (next - previous) * smoothing.coerceIn(0.01f, 1f)
    }

    private fun normalized(
        value: Float,
        minimum: Float,
        maximum: Float
    ): Float {
        return value.coerceIn(minimum, maximum)
    }

    @Synchronized
    fun update(
        leftEyeOpen: Float?,
        rightEyeOpen: Float?,
        mouthOpening: Float?,
        smileProbability: Float?,
        yawDegrees: Float,
        pitchDegrees: Float,
        rollDegrees: Float
    ): AvatarMotionState {

        val left = leftEyeOpen?.let {
            normalized(it, 0f, 1f)
        } ?: currentState.leftEyeOpen

        val right = rightEyeOpen?.let {
            normalized(it, 0f, 1f)
        } ?: currentState.rightEyeOpen

        val averageEyeOpen = (left + right) / 2f

        val eyesOpen = averageEyeOpen > 0.25f

        val blinkDetected =
            previousEyesOpen && !eyesOpen

        if (blinkDetected) {
            totalBlinks++
        }

        previousEyesOpen = eyesOpen

        val mouth = mouthOpening?.let {
            normalized(it, 0f, 1f)
        } ?: currentState.mouthOpen

        val smile = smileProbability?.let {
            normalized(it, 0f, 1f)
        } ?: currentState.smile

        val yaw = normalized(
            yawDegrees / 35f,
            -1f,
            1f
        )

        val pitch = normalized(
            pitchDegrees / 25f,
            -1f,
            1f
        )

        val roll = normalized(
            rollDegrees / 25f,
            -1f,
            1f
        )

        currentState = AvatarMotionState(
            leftEyeOpen = smooth(
                currentState.leftEyeOpen,
                left
            ),
            rightEyeOpen = smooth(
                currentState.rightEyeOpen,
                right
            ),
            mouthOpen = smooth(
                currentState.mouthOpen,
                mouth
            ),
            smile = smooth(
                currentState.smile,
                smile
            ),
            headYaw = smooth(
                currentState.headYaw,
                yaw
            ),
            headPitch = smooth(
                currentState.headPitch,
                pitch
            ),
            headRoll = smooth(
                currentState.headRoll,
                roll
            ),
            isBlinking = !eyesOpen,
            blinkDetected = blinkDetected,
            blinkCount = totalBlinks
        )

        return currentState
    }

    @Synchronized
    fun getCurrentState(): AvatarMotionState {
        return currentState
    }

    @Synchronized
    fun reset() {
        currentState = AvatarMotionState()
        previousEyesOpen = true
        totalBlinks = 0
    }
}
