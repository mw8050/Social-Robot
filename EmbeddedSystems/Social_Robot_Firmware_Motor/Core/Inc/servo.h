/*
 * servo.h
 *
 * Header file for servo control module
 *
 *  Created on: Mar 29, 2026
 *      Author: Manuel Waisbord
 */

#ifndef INC_SERVO_H_
#define INC_SERVO_H_

#include "stm32h5xx_hal.h"
#include <stdint.h>

// Number of positions in each servo's lookup table.
#define NUM_SERVO_POSITIONS 6

// Servo structure to store state of each servo as well as
// store information for control of each
typedef struct {

    // Timer module used for PWM generation on this servo
    TIM_HandleTypeDef *htim;

    // Timer channel used for PWM generation on this servo
    uint32_t channel;

    // Minimum CCR value for this servo (established by manual calibration)
    uint16_t min_ccr;

    // Maximum CCR value for this servo (established by manual calibration)
    uint16_t max_ccr;

    // Servo position lut
    uint16_t pos_lut[NUM_SERVO_POSITIONS];

    // Current position this servo is in. Used as index into pos_lut
    uint8_t current_position;

    // Target position this servo will move to. Used as index into pos_lut
    uint8_t target_position;

} Servo_t;

// Initialize a specific servo (does not include starting the PWM)
void servo_init(Servo_t *servo, TIM_HandleTypeDef *htim, uint32_t channel);

// Start the PWM for a specific servo
void servo_start(Servo_t *servo);

// Write to CCR register for a servo
void servo_write_ccr(Servo_t *servo, uint16_t ccr_value);

// Manually set calibration values and compute the 6 evenly spaced duty cycles for the LUT
void servo_set_calibration(Servo_t *servo, uint16_t min_ccr, uint16_t max_ccr);

// Move a servo to a position directly. Used primarily for resetting and calibration
void servo_move_to_position(Servo_t *servo, uint8_t position);

// Set target position. A servo will move to this position incrementally
void servo_set_target_position(Servo_t *servo, uint8_t target_pos);

// Move servo one step from current position towards its internal target position
void servo_step_towards_target(Servo_t *servo);

#endif /* INC_SERVO_H_ */
