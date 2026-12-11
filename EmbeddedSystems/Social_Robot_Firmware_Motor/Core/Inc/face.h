#ifndef FACE_H
#define FACE_H

#include <stdint.h>

#define FACE_DEFAULT_EYE_HEIGHT 10

typedef enum {
    FACE_NEUTRAL,
    FACE_HAPPY,
    FACE_SAD,
    FACE_ANGRY,
    FACE_SURPRISED
} FaceExpression;

typedef enum {
    MOUTH_NEUTRAL,
    MOUTH_HAPPY,
    MOUTH_OPEN
} MouthShape;

// Eyebrow types
typedef enum {
	EYEBROW_HIDDEN,
	EYEBROW_FLAT,
	EYEBROW_SLANT_UP_RIGHT,
	EYEBROW_SLANT_UP_LEFT
} EyebrowShape;

// Left and right are from the viewer's perspective
typedef struct {
    uint8_t left_eye_height;
    uint8_t right_eye_height;
    MouthShape mouth_shape;
    EyebrowShape left_eyebrow;
    EyebrowShape right_eyebrow;
} FaceState;

void Face_DrawEyes(uint8_t eye_height);
void Face_DrawMouth(MouthShape shape);
void DrawEyebrow(int eye_x, EyebrowShape shape);

// Clear the framebuffer and draw both features from the supplied state
void Face_DrawState(const FaceState *state);

void Face_DrawExpression(FaceExpression expression);
void Face_DrawExpressionWithEyeHeight(FaceExpression expression, uint8_t eye_height);
void Face_DrawNeutral(void);
void Face_DrawHappy(void);

#endif
