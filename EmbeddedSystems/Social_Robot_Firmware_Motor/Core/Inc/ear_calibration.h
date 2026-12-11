#ifndef INC_EAR_CALIBRATION_H_
#define INC_EAR_CALIBRATION_H_

#include <stdbool.h>
#include <stdint.h>

#define EAR_CALIBRATION_QUEUE_SIZE 64U

// Create the queue before starting the face task
void ear_calibration_init(void);

// USB interrupt puts each received command into the queue
void ear_calibration_receive(uint8_t command);
uint32_t ear_calibration_queue_space(void);

// Called from the face task. This never waits for serial traffic
void ear_calibration_update(void);
bool ear_calibration_is_active(void);

#endif
