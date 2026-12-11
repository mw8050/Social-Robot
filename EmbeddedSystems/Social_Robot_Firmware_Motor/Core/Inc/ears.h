#ifndef INC_EARS_H_
#define INC_EARS_H_

#include "stm32h5xx_hal.h"
#include <stdbool.h>

typedef enum {
    EAR_SERVO1,  // J11 pin 1, PC6, TIM8 CH1
    EAR_SERVO0,  // J11 pin 2, PC7, TIM8 CH2
    EAR_COUNT
} EarServo;

typedef struct {
    uint16_t home_us;
    uint16_t forward_us;
} EarPositions;

// Set both ears to home and start their PWM outputs
void ears_init(TIM_HandleTypeDef *htim);

// Move the ears for Interested, or remember the pose during calibration
void ears_set_interested(bool interested);

// Call these from the face task, which owns the servos during normal operation
EarPositions ears_get_positions(EarServo ear);
void ears_begin_calibration(void);
void ears_preview(EarServo ear, uint16_t pulse_us);
void ears_finish_calibration(const EarPositions positions[EAR_COUNT]);

#endif
