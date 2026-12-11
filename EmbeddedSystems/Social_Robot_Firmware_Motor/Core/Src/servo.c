/*
 * servo.c
 *
 * Source code file for servo control module
 *
 *  Created on: Mar 29, 2026
 *      Author: Manuel Waisbord
 */

#include "servo.h"

// Project 4 used 0.8 us per count. TIM8 uses 1 us per count.
// These values preserve the old pulse widths for the lookup table.
#define SERVO_DEFAULT_MIN_CCR 640U
#define SERVO_DEFAULT_MAX_CCR 1760U

// Initialize a specific servo (does not include starting the PWM)
void servo_init(Servo_t *servo, TIM_HandleTypeDef *htim, uint32_t channel) {

    // Set timer module information
    servo->htim = htim;
    servo->channel = channel;

    // Set default values for min and max CCR and generate LUT (pre-computed for now)
    servo_set_calibration(servo, SERVO_DEFAULT_MIN_CCR, SERVO_DEFAULT_MAX_CCR);

    // Zero out current and target position
    servo->current_position = 0;
    servo->target_position = 0;

}

// Start the PWM for a specific servo
void servo_start(Servo_t *servo) {

    HAL_TIM_PWM_Start(servo->htim, servo->channel);
}

// Write to CCR register for a servo
void servo_write_ccr(Servo_t *servo, uint16_t _value) {

    __HAL_TIM_SET_COMPARE(servo->htim, servo->channel, _value);
}

// Manually set calibration values and compute the 6 evenly spaced duty cycles for the LUT
void servo_set_calibration(Servo_t *servo, uint16_t min_ccr, uint16_t max_ccr) {

    // set minmum and maximum ccr in struct
    servo->min_ccr = min_ccr;
    servo->max_ccr = max_ccr;


    for (int i = 0; i < NUM_SERVO_POSITIONS; i++) {

        servo->pos_lut[i] = min_ccr + ((max_ccr - min_ccr) * i) / (NUM_SERVO_POSITIONS - 1);

    }
}

// Move a servo to a position directly. Used primarily for resetting and calibration
void servo_move_to_position(Servo_t *servo, uint8_t position) {

    // Do not do anything if position is not possible
    if (position >= NUM_SERVO_POSITIONS) {
        return;
    }

    // servo is moving immediately to this position, so set it as curent and target
    servo->current_position = position;
    servo->target_position = position;

    // Move there
    servo_write_ccr(servo, servo->pos_lut[position]);


}

// Set target position. A servo will move to this position incrementally
void servo_set_target_position(Servo_t *servo, uint8_t target_pos) {

    // Do not do anything if target position is not possible
    if (target_pos >= NUM_SERVO_POSITIONS) {
        return;
    }

    servo->target_position = target_pos;

}

// Move servo one step from current position towards its internal target position
void servo_step_towards_target(Servo_t *servo) {

    // If target is in front of current
    if (servo->current_position < servo->target_position) {

        // Move forward one step
        servo->current_position++;

    } else if (servo->current_position > servo->target_position) {

        // Move backward one step
        servo->current_position--;

    } else { // Already at target

        return;

    }

    // Make the movement
    servo_write_ccr(servo, servo->pos_lut[servo->current_position]);


}


