#include "face_app.h"
#include "display.h"
#include "ears.h"
#include "face.h"
#include "face_animations.h"
#include "idle_animation.h"
#include <stdbool.h>

enum {
    UPDATE_INTERVAL_MS = 10,
    BLINK_INTERVAL_MS = 3000,
    MOUTH_INTERVAL_MS = 2000,
    INTERESTED_INTERVAL_MS = 5000,
    INTERESTED_HOLD_MS = 1500
};

static AnimationPlayer blink_player;
static AnimationPlayer mouth_player;
static uint32_t last_update_ms;
static uint32_t last_blink_ms;
static uint32_t last_mouth_ms;

// The same timestamp measures the pose hold and the time between starts
static bool interested_active;
static uint32_t last_interested_start_ms;

// Current display mode
static FaceAppMode display_mode;

// Select the eye heights and mouth shape before publishing the whole face
static void RenderFace(void) {
    FaceState face = {
        .left_eye_height = FACE_DEFAULT_EYE_HEIGHT,
        .right_eye_height = FACE_DEFAULT_EYE_HEIGHT,
        .mouth_shape = MOUTH_HAPPY
    };

    if (interested_active) {
        // Keep the viewer's left eye open and narrow the right eye
        face.right_eye_height = FACE_DEFAULT_EYE_HEIGHT / 2;
        face.mouth_shape = MOUTH_NEUTRAL;
        face.left_eyebrow = EYEBROW_FLAT;
        face.right_eyebrow = EYEBROW_SLANT_UP_RIGHT;
    } else {
        // A blink uses the same height for both eyes
        uint8_t blink_height = FACE_DEFAULT_EYE_HEIGHT;
        AnimationPlayer_GetValue(&blink_player, &blink_height);
        face.left_eye_height = blink_height;
        face.right_eye_height = blink_height;

        // Use the current mouth frame when the player has a valid shape
        uint8_t mouth_value;
        if (AnimationPlayer_GetValue(&mouth_player, &mouth_value) && mouth_value <= MOUTH_OPEN) {
            face.mouth_shape = (MouthShape)mouth_value;
        }
    }

    Face_DrawState(&face);
    Display_Update();
}

void FaceApp_SetMode(FaceAppMode mode, uint32_t now_ms) {

	// A mode switch can end Interested before its timer expires
	if (interested_active) {
		ears_set_interested(false);
	}
	display_mode = mode;
	interested_active = false;

	if (display_mode == DISPLAY_MODE_IDLE) {

		// Clear old face, draw RIT, and publish frame
		Display_Clear();
		idle_animation_draw();
		Display_Update();
		return;

	}

	// Start face animations in default state
	AnimationPlayer_Init(&blink_player);
	AnimationPlayer_Init(&mouth_player);

	// Start the animation timers from the moment we enter face mode
	last_update_ms = now_ms;
	last_blink_ms = now_ms;
	last_mouth_ms = now_ms;
	last_interested_start_ms = now_ms;

	RenderFace();

}

void FaceApp_Update(uint32_t now_ms) {

	// Idle screen is static (FOR NOW)
	if (display_mode == DISPLAY_MODE_IDLE) {
		return;
	}

    // Keep animation updates at least 10 ms apart
    uint32_t delta_ms = now_ms - last_update_ms;
    if (delta_ms < UPDATE_INTERVAL_MS) {
        return;
    }
    last_update_ms = now_ms;

    // Keep the pose on screen for the full hold before resuming normal playback
    if (interested_active) {
        uint32_t held_ms = now_ms - last_interested_start_ms;
        if (held_ms >= INTERESTED_HOLD_MS) {
            interested_active = false;
            ears_set_interested(false);

            // Move the normal animation schedules forward by the time held.
            last_blink_ms += held_ms;
            last_mouth_ms += held_ms;
            RenderFace();
        }
        return;
    }

    // Advance both players independently before triggering either one
    bool blink_changed = AnimationPlayer_Update(&blink_player, delta_ms) != 0;
    bool mouth_changed = AnimationPlayer_Update(&mouth_player, delta_ms) != 0;
    bool redraw = blink_changed || mouth_changed;

    // Let a running blink or mouth sequence finish before changing expressions
    if (now_ms - last_interested_start_ms >= INTERESTED_INTERVAL_MS &&
        !AnimationPlayer_IsPlaying(&blink_player) &&
        !AnimationPlayer_IsPlaying(&mouth_player)) {
        interested_active = true;
        last_interested_start_ms = now_ms;
        ears_set_interested(true);
        RenderFace();
        return;
    }

    if ((uint32_t)(now_ms - last_blink_ms) >= BLINK_INTERVAL_MS) {
        AnimationPlayer_Play(&blink_player, &ANIMATION_BLINK);
        last_blink_ms = now_ms;
        redraw = true;
    }

    if ((uint32_t)(now_ms - last_mouth_ms) >= MOUTH_INTERVAL_MS) {
        AnimationPlayer_Play(&mouth_player, &ANIMATION_MOUTH);
        last_mouth_ms = now_ms;
        redraw = true;
    }

    if (redraw) {
        RenderFace();
    }
}
