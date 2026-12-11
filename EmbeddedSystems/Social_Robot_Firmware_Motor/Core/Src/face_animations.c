#include "face_animations.h"
#include "face.h"

// Each blink frame stores an eye height in pixels
static const AnimationFrame blink_frames[] =
{
    {70, 5},  // Halfway closed
    {90, 1},  // Closed
    {70, 5}   // Reopening
};

const AnimationDefinition ANIMATION_BLINK =
{
    .frames = blink_frames,
    .frame_count = sizeof blink_frames / sizeof blink_frames[0],
    .loop = false,
    .idle_value = FACE_DEFAULT_EYE_HEIGHT
};

// Each mouth frame stores the shape to draw
static const AnimationFrame mouth_frames[] =
{
    {150, MOUTH_HAPPY},
    {200, MOUTH_OPEN},
    {150, MOUTH_HAPPY}
};

const AnimationDefinition ANIMATION_MOUTH =
{
    .frames = mouth_frames,
    .frame_count = sizeof mouth_frames / sizeof mouth_frames[0],
    .loop = false,
    .idle_value = MOUTH_HAPPY
};
