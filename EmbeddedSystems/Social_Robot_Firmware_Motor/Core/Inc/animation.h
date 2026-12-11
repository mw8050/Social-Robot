#ifndef ANIMATION_H
#define ANIMATION_H

#include <stdbool.h>
#include <stdint.h>

// One frame in an animation sequence.
typedef struct
{
    uint16_t duration_ms;
    uint8_t value;
} AnimationFrame;

// Frames and the value to use after a one-shot animation ends.
typedef struct
{
    const AnimationFrame *frames;
    uint16_t frame_count;
    bool loop;
    uint8_t idle_value;
} AnimationDefinition;

// Playback state for one animated feature
typedef struct {
    const AnimationDefinition *animation;
    uint16_t current_frame;
    uint32_t elapsed_ms;
    bool playing;
} AnimationPlayer;

void AnimationPlayer_Init(AnimationPlayer *player);
void AnimationPlayer_Play(AnimationPlayer *player, const AnimationDefinition *animation);

// Returns 1 when at least one frame boundary is crossed
int AnimationPlayer_Update(AnimationPlayer *player, uint32_t delta_ms);

// Returns the frame or idle value. On failure, leaves the output untouched
bool AnimationPlayer_GetValue(const AnimationPlayer *player, uint8_t *value);

bool AnimationPlayer_IsPlaying(const AnimationPlayer *player);

#endif
