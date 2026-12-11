/*
 * ears.c
 *
 * Control the two ear servos through the PWM channels on J11.
 */

#include "ears.h"
#include "servo.h"

static Servo_t servos[EAR_COUNT];

// TIM8 uses 1 us per compare count. The mirrored mounts start in opposite directions
static EarPositions ear_positions[EAR_COUNT] = {
    [EAR_SERVO1] = {.home_us = 1004U, .forward_us = 1500U},
    [EAR_SERVO0] = {.home_us = 1100U, .forward_us = 1436U},
};

static bool interested_pose;
static bool calibration_active;

void ears_init(TIM_HandleTypeDef *htim) {
    servo_init(&servos[EAR_SERVO1], htim, TIM_CHANNEL_1);
    servo_init(&servos[EAR_SERVO0], htim, TIM_CHANNEL_2);

    // Set both compare registers before enabling PWM
    ears_set_interested(false);
    servo_start(&servos[EAR_SERVO1]);
    servo_start(&servos[EAR_SERVO0]);
}

void ears_set_interested(bool interested) {
    interested_pose = interested;

    // The calibration preview owns the outputs until we finish or cancel
    if (calibration_active) {
        return;
    }

    for (EarServo ear = EAR_SERVO1; ear < EAR_COUNT; ear++) {
        uint16_t pulse_us = interested ? ear_positions[ear].forward_us : ear_positions[ear].home_us;
        servo_write_ccr(&servos[ear], pulse_us);
    }
}

EarPositions ears_get_positions(EarServo ear) {
    return ear_positions[ear];
}

void ears_begin_calibration(void) {
    calibration_active = true;

    for (EarServo ear = EAR_SERVO1; ear < EAR_COUNT; ear++) {
        ears_preview(ear, ear_positions[ear].home_us);
    }
}

void ears_preview(EarServo ear, uint16_t pulse_us) {
    servo_write_ccr(&servos[ear], pulse_us);
}

void ears_finish_calibration(const EarPositions positions[EAR_COUNT]) {
    // A null pointer cancels without replacing the previous positions.
    if (positions != NULL) {
        for (EarServo ear = EAR_SERVO1; ear < EAR_COUNT; ear++) {
            ear_positions[ear] = positions[ear];
        }
    }

    calibration_active = false;
    ears_set_interested(interested_pose);
}
