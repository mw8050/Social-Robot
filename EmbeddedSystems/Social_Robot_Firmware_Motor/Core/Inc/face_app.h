#ifndef FACE_APP_H
#define FACE_APP_H

#include <stdint.h>

typedef enum {
	DISPLAY_MODE_FACE,
	DISPLAY_MODE_IDLE
} FaceAppMode;

// Select and draw a display mode from the face task
void FaceApp_SetMode(FaceAppMode mode, uint32_t now_ms);

// Advance the eye and mouth animations using the current millisecond tick
void FaceApp_Update(uint32_t now_ms);

#endif
