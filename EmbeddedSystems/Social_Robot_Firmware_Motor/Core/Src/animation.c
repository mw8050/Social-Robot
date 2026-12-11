#include "animation.h"

#include <stddef.h>

void AnimationPlayer_Init(AnimationPlayer *player)
{
    if (player == NULL)
    {
        return;
    }

    player->animation = NULL;
    player->current_frame = 0;
    player->elapsed_ms = 0;
    player->playing = false;
}

void AnimationPlayer_Play(AnimationPlayer *player, const AnimationDefinition *animation) {
    if (player == NULL || animation == NULL || animation->frames == NULL || animation->frame_count == 0) {
        return;
    }

    // Require positive durations so playback always makes progress.
    for (uint16_t i = 0; i < animation->frame_count; ++i) {
        if (animation->frames[i].duration_ms == 0) {
            return;
        }
    }

    player->animation = animation;
    player->current_frame = 0;
    player->elapsed_ms = 0;
    player->playing = true;
}

int AnimationPlayer_Update(AnimationPlayer *player, uint32_t delta_ms) {

	// Ensure player is in acceptable state
    if (player == NULL || !player->playing || player->animation == NULL) {
        return 0;
    }

    // Load up the animation that the player is playing
    const AnimationDefinition *animation = player->animation;


    // Use a wider sum so a large update can span multiple frames
    uint64_t remaining = (uint64_t)player->elapsed_ms + delta_ms;


    int frame_changed = 0;

    while (player->playing)
    {
        uint16_t duration = animation->frames[player->current_frame].duration_ms;
        if (remaining < duration)
        {
            break;
        }

        remaining -= duration;
        ++player->current_frame;
        frame_changed = 1;

        if (player->current_frame == animation->frame_count)
        {
            // Loop from the first frame or let a one-shot return to idle
            player->current_frame = 0;
            player->playing = animation->loop;
        }
    }

    player->elapsed_ms = player->playing ? (uint32_t)remaining : 0;
    return frame_changed;
}

bool AnimationPlayer_GetValue(
    const AnimationPlayer *player,
    uint8_t *value
)
{
    if (player == NULL || value == NULL || player->animation == NULL)
    {
        return false;
    }

    const AnimationDefinition *animation = player->animation;
    if (player->playing)
    {
        *value = animation->frames[player->current_frame].value;
    }
    else
    {
        *value = animation->idle_value;
    }

    return true;
}

bool AnimationPlayer_IsPlaying(const AnimationPlayer *player)
{
    return player != NULL && player->playing;
}
