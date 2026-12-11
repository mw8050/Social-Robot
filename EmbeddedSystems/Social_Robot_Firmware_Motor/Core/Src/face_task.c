/*
 * face_task.c
 *
 * Source code for updating the eye and mouth animations
 *
 *  Created on: Dec 1, 2026
 *      Author: Manuel Waisbord <waisbordmanuel@gmail.com>
 */

#include "face_task.h"
#include "ear_calibration.h"
#include "calibration_usb.h"
#include "motor_driver.h"
#include "face_app.h"
#include "main.h"
#include "cmsis_os2.h"
#include <stddef.h>
#include <stdint.h>


// RTOS tick rate is 1000 Hz (1000 ticks per sec or 1 tick per 1ms), 10 ticks = 10ms
#define FACE_PERIOD_UPDATE_TICKS 10U

// Select which screen to draw when face task starts
#define STARTUP_DISPLAY_MODE DISPLAY_MODE_FACE

// Handle for the face animation task
static osThreadId_t face_task_handle;

// Attributes for the face animation task
static const osThreadAttr_t face_task_attributes = {
		.name = "face_task",
		.stack_size = 384 * 4, // bytes, including the calibration serial replies
		.priority = osPriorityNormal,
};

static void face_task(void *argument) {

	// Start USB after the scheduler and calibration queue are ready
	calibration_usb_init();

	// Start both animation timers and draw the initial face.
	// Also, since the RTOS ticks are 1 ms each, the RTOS tick count also represents elapsed ms. Yipee!
	uint32_t last_update_tick = osKernelGetTickCount();

	// Draw selected screen with current RTOS tick as start time
	FaceApp_SetMode(STARTUP_DISPLAY_MODE, last_update_tick);

	while (1) {

		// Give the face update the allocated amount of ticks (or ms)
		uint32_t next_update_tick = last_update_tick + FACE_PERIOD_UPDATE_TICKS;

		// Block until time is up
		(void) osDelayUntil(next_update_tick);

		// read actual wake time, in case it is late
		last_update_tick = osKernelGetTickCount();

		// Route USB keys, then send replies from this task only.
		calibration_usb_poll();
		ear_calibration_update();
		motor_terminal_flush();

		// Update facial application
		FaceApp_Update(last_update_tick);

	}

}

void face_task_init(void) {

	// Create the task
	face_task_handle = osThreadNew(face_task, NULL, &face_task_attributes);

	// Stop if something went wrong
	if (face_task_handle == NULL) {
		Error_Handler();
	}

}
