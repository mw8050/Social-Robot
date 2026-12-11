/*
 * ear_calibration.c
 *
 * Queued adjust-and-confirm calibration, using USB keys.
 * (Definitely didn't just steal this from RTES project 4 and alter it for this)
 */

#include "ear_calibration.h"
#include "calibration_usb.h"
#include "ears.h"
#include "cmsis_os2.h"
#include <stdio.h>

#define CALIBRATION_STEP_US 16
#define CALIBRATION_MIN_US  0
#define CALIBRATION_MAX_US  4000

static osMessageQueueId_t command_queue;
static EarPositions pending_positions[EAR_COUNT];
static EarServo selected_ear;
static uint16_t preview_us;
static bool setting_forward;
static bool calibrating;
static bool previous_was_cr;
static char reply[128];

void ear_calibration_init(void) {
    command_queue = osMessageQueueNew(EAR_CALIBRATION_QUEUE_SIZE, sizeof(uint8_t), NULL);
}

void ear_calibration_receive(uint8_t command) {
    if (command_queue != NULL) {
        (void) osMessageQueuePut(command_queue, &command, 0U, 0U);
    }
}

uint32_t ear_calibration_queue_space(void) {
    return command_queue == NULL ? 0U : osMessageQueueGetSpace(command_queue);
}

static void show_position(void) {
    unsigned int j11_pin = selected_ear == EAR_SERVO1 ? 1U : 2U;
    const char *pose = setting_forward ? "forward" : "home";

    snprintf(reply, sizeof(reply), "J11 pin %u %s: %u us. +/- adjust, Enter saves, q cancels.\r\n",
             j11_pin, pose, (unsigned int) preview_us);
}

static void start_calibration(void) {
    for (EarServo ear = EAR_SERVO1; ear < EAR_COUNT; ear++) {
        pending_positions[ear] = ears_get_positions(ear);
    }

    selected_ear = EAR_SERVO1;
    setting_forward = false;
    preview_us = pending_positions[selected_ear].home_us;
    calibrating = true;
    ears_begin_calibration();
    show_position();
}

static void save_position(void) {
    EarPositions *positions = &pending_positions[selected_ear];

    if (!setting_forward) {
        positions->home_us = preview_us;
        setting_forward = true;
        // Start adjusting forward from the home position just saved
        show_position();
        return;
    }

    positions->forward_us = preview_us;

    if (selected_ear == EAR_SERVO1) {
        // Put the first ear back at home while adjusting the second
        ears_preview(selected_ear, positions->home_us);
        selected_ear = EAR_SERVO0;
        setting_forward = false;
        preview_us = pending_positions[selected_ear].home_us;
        show_position();
        return;
    }

    ears_finish_calibration(pending_positions);
    calibrating = false;
    snprintf(reply, sizeof(reply), "Saved in RAM (home/forward us): J11 pin 1 %u/%u, pin 2 %u/%u.\r\n",
             (unsigned int) pending_positions[EAR_SERVO1].home_us,
             (unsigned int) pending_positions[EAR_SERVO1].forward_us,
             (unsigned int) pending_positions[EAR_SERVO0].home_us,
             (unsigned int) pending_positions[EAR_SERVO0].forward_us);
}

static void handle_command(uint8_t command) {
    // Treat a terminal's CR+LF as one Enter press
    bool is_enter = command == '\r' || (command == '\n' && !previous_was_cr);
    previous_was_cr = command == '\r';

    if (!calibrating) {
        if (command == 'c') {
            start_calibration();
        } else if (command == '?') {
            snprintf(reply, sizeof(reply), "c starts ear calibration. +/- adjust, Enter saves, q cancels.\r\n");
        }
        return;
    }

    if (command == '+' || command == '-') {
        int next_us = (int) preview_us;
        next_us += command == '+' ? CALIBRATION_STEP_US : -CALIBRATION_STEP_US;

        if (next_us >= CALIBRATION_MIN_US && next_us <= CALIBRATION_MAX_US) {
            preview_us = (uint16_t) next_us;
            ears_preview(selected_ear, preview_us);
        }

        show_position();
    } else if (is_enter) {
        save_position();
    } else if (command == 'q') {
        ears_finish_calibration(NULL);
        calibrating = false;
        snprintf(reply, sizeof(reply), "Calibration cancelled. Previous positions restored.\r\n");
    } else if (command == '?') {
        show_position();
    }
}

void ear_calibration_update(void) {
    if (command_queue == NULL) {
        return;
    }

    // Finish sending the previous reply before processing another command
    // If USB is busy, yield to the normal face update and retry next time
    if (reply[0] != '\0') {
        if (!calibration_usb_write(reply)) {
            return;
        }
        reply[0] = '\0';
    }

    uint8_t command;
    if (osMessageQueueGet(command_queue, &command, NULL, 0U) == osOK) {
        handle_command(command);
    }
}

bool ear_calibration_is_active(void) {
    return calibrating;
}
