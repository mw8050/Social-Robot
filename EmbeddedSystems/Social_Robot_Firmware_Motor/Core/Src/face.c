#include "face.h"
#include "display.h"
#include <stddef.h>

enum
{
    EYE_WIDTH = 10,
    LEFT_EYE_X = 14,
    RIGHT_EYE_X = 40,
    EYE_Y = 20,
    MOUTH_LEFT_X = 20,
    MOUTH_RIGHT_X = 43,
    NEUTRAL_MOUTH_Y = 45,
    SMILE_BOTTOM_Y = 49,
	SMILE_CORNER_RISE = 7,
	EYEBROW_WIDTH = 10,
	EYEBROW_HEIGHT = 2,
	EYEBROW_FLAT_Y = EYE_Y - 4,
	EYEBROW_INNER_Y = EYE_Y - 2,
	EYEBROW_RISE = 3
};

static void DrawFacePixel(int x, int y)
{
    Display_SetPixel((uint8_t)x, (uint8_t)y, 247, 105, 2);
}


// Draw one eye, keeping it vertically centered as it closes.
static void DrawEye(int eye_x, uint8_t eye_height) {
    if (eye_height > FACE_DEFAULT_EYE_HEIGHT) {
        eye_height = FACE_DEFAULT_EYE_HEIGHT;
    }

    int start_y = EYE_Y + (FACE_DEFAULT_EYE_HEIGHT - eye_height) / 2;

    for (int y = start_y; y < start_y + eye_height; ++y) {
        for (int x = eye_x; x < eye_x + EYE_WIDTH; ++x) {
            DrawFacePixel(x, y);
        }
    }
}

// Draw an eyebrow centered over the eye's normal position
void DrawEyebrow(int eye_x, EyebrowShape shape) {

	if (shape == EYEBROW_HIDDEN) {
		return;
	}

	int start_x = eye_x + (EYE_WIDTH - EYEBROW_WIDTH) / 2;
	int span = EYEBROW_WIDTH - 1;

	for (int column = 0; column < EYEBROW_WIDTH; column++) {

		int top_y = EYEBROW_FLAT_Y;

		if (shape == EYEBROW_SLANT_UP_RIGHT) {

			// Rows increase as you move upwards, as per "slant up right"
			int rise = (column * EYEBROW_RISE + span / 2) / span;
			top_y = EYEBROW_INNER_Y - rise;

		}

		// TODO: Implement later
		else if (shape == EYEBROW_SLANT_UP_LEFT) {}

		for (int y = top_y; y < top_y + EYEBROW_HEIGHT; y++) {
			DrawFacePixel(start_x + column, y);
		}

	}


}


void Face_DrawEyes(uint8_t eye_height) {
    // A normal blink gives both eyes the same height.
    DrawEye(LEFT_EYE_X, eye_height);
    DrawEye(RIGHT_EYE_X, eye_height);
}


void Face_DrawMouth(MouthShape shape)
{
    switch (shape)
    {
        case MOUTH_NEUTRAL:
            for (int x = MOUTH_LEFT_X; x <= MOUTH_RIGHT_X; ++x)
            {
                DrawFacePixel(x, NEUTRAL_MOUTH_Y);
            }
            break;

        case MOUTH_HAPPY:
        	const int mouth_span  = MOUTH_RIGHT_X - MOUTH_LEFT_X;
        	const int mouth_span_squared = mouth_span * mouth_span;

        	for (int x = MOUTH_LEFT_X; x <= MOUTH_RIGHT_X; ++x) {

        		// Double the distance so the center can sit between columns
        		int distance_from_center = 2 * (x - MOUTH_LEFT_X) - mouth_span;

        		// Raise corners using parabolic curve
        		int rise_numerator = SMILE_CORNER_RISE * distance_from_center * distance_from_center;
        		int rise = (rise_numerator + mouth_span_squared / 2) / mouth_span_squared;

        		DrawFacePixel(x, SMILE_BOTTOM_Y - rise);

        	}
        	break;

        case MOUTH_OPEN:
        {
            const int center_x = 32;
            const int center_y = 46;
            const int radius_x = 7;
            const int radius_y = 5;
            const int radius_x_squared = radius_x * radius_x;
            const int radius_y_squared = radius_y * radius_y;

            for (int dy = -radius_y; dy <= radius_y; ++dy) {
                for (int dx = -radius_x; dx <= radius_x; ++dx) {
                    // Multiply through by both squared radii to use integer math
                    if (dx * dx * radius_y_squared + dy * dy * radius_x_squared <= radius_x_squared * radius_y_squared) {
                        DrawFacePixel(center_x + dx, center_y + dy);
                    }
                }
            }
            break;
        }

        default:
            break;
    }
}

void Face_DrawState(const FaceState *state) {
    if (state == NULL) {
        return;
    }

    Display_Clear();
    DrawEye(LEFT_EYE_X, state->left_eye_height);
    DrawEye(RIGHT_EYE_X, state->right_eye_height);
    Face_DrawMouth(state->mouth_shape);
    DrawEyebrow(LEFT_EYE_X, state->left_eyebrow);
    DrawEyebrow(RIGHT_EYE_X, state->right_eyebrow);
}

void Face_DrawExpressionWithEyeHeight(
    FaceExpression expression,
    uint8_t eye_height
) {
    FaceState face = {
        .left_eye_height = eye_height,
        .right_eye_height = eye_height,
        .mouth_shape = expression == FACE_HAPPY ? MOUTH_HAPPY : MOUTH_NEUTRAL,
        .right_eyebrow = EYEBROW_HIDDEN,
		.left_eyebrow = EYEBROW_HIDDEN
    };
    Face_DrawState(&face);
}

void Face_DrawExpression(FaceExpression expression)
{
    Face_DrawExpressionWithEyeHeight(expression, FACE_DEFAULT_EYE_HEIGHT);
}

void Face_DrawNeutral(void)
{
    Face_DrawExpression(FACE_NEUTRAL);
}

void Face_DrawHappy(void)
{
    Face_DrawExpression(FACE_HAPPY);
}
