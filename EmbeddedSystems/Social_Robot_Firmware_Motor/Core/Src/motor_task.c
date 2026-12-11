/* Arm terminal and task. Plain text commands make bench testing easier.
 * Terminal, joint settings, diagnostics and single-joint movement.
 */
#include "motor_driver.h"
#include "motor_uart.h"
#include "app_freertos.h"
#include "calibration_usb.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdarg.h>
#include <errno.h>

#define INPUT_SIZE 128U
#define REPLY_SIZE 160U
#define DXL_PING 0x01U
#define DXL_REBOOT 0x08U
#define DXL_DRIVE_MODE 10U
#define DXL_MAX_POSITION_LIMIT 48U
#define DXL_TORQUE_ENABLE 64U
#define DXL_HARDWARE_ERROR_STATUS 70U
#define DXL_STATUS_ALERT 0x80U
#define DXL_PROFILE_ACCELERATION 108U
#define DXL_GOAL_POSITION 116U
#define DXL_MOVING 122U
#define DXL_PRESENT_POSITION 132U
#define DXL_MODEL_XC430_T240BB 1080U
#define DXL_MODEL_2XC430_W250 1160U

// Bench movement limits for velocity-based profile mode.
#define MOVE_MAX_STEP 16
#define CALIBRATION_STEP 4
#define MOVE_ENDPOINT_TOLERANCE 4
#define MOVE_MAX_VELOCITY 10U
#define MOVE_MAX_ACCELERATION 10U

typedef enum {
    MOVE_RELATIVE,
    MOVE_ABSOLUTE,
    MOVE_TOGGLE_ENDPOINTS,
    MOVE_CALIBRATION_STEP
} MoveMode;

typedef enum {
    CALIBRATION_IDLE,
    CALIBRATION_LOW,
    CALIBRATION_HOME,
    CALIBRATION_HIGH
} CalibrationStage;

static osMessageQueueId_t input_queue, output_queue;
static osThreadId_t motor_handle;
static MotorCalibration calibration;

// Hold the new positions separately until the final Enter confirms them.
static CalibrationStage calibration_stage;
static unsigned calibration_slot;
static MotorJoint pending_joint;
static char pending_reply[REPLY_SIZE];
static char line[INPUT_SIZE];
static size_t line_size;
static bool line_overflow;
static uint8_t tx[MOTOR_PACKET_MAX];

static void say(const char *format, ...) {
    char text[REPLY_SIZE] = {0};
    va_list args;
    va_start(args, format);
    vsnprintf(text, sizeof(text), format, args);
    va_end(args);
    /* Backpressure avoids quietly dropping a save/error result. */
    osMessageQueuePut(output_queue, text, 0, osWaitForever);
}

void motor_terminal_receive(uint8_t byte) {
    if (input_queue) osMessageQueuePut(input_queue, &byte, 0, 0);
}

uint32_t motor_terminal_space(void) {
    return input_queue ? osMessageQueueGetSpace(input_queue) : 0;
}

void motor_terminal_flush(void) {
    /* Face task is the only caller and remains the only USB reply writer. */
    if (!output_queue) return;
    if (!pending_reply[0]) osMessageQueueGet(output_queue, pending_reply, NULL, 0);
    if (pending_reply[0] && calibration_usb_write(pending_reply)) pending_reply[0] = 0;
}

static bool number(const char *text, uint32_t max, uint32_t *out) {
    if (!text || !*text || *text == '-') return false;
    char *end;
    errno = 0;
    unsigned long value = strtoul(text, &end, 10);
    if (errno || *end || value > max) return false;
    *out = (uint32_t)value;
    return true;
}

static bool exchange(uint8_t port, uint8_t id, size_t length, size_t expected_size, MotorReply *reply) {
    return motor_uart_exchange(port, id, tx, length, expected_size, reply);
}

static void reboot_motor(uint8_t port, uint8_t id) {
    MotorReply reply;
    size_t length = motor_packet(id, DXL_REBOOT, NULL, 0U, tx, sizeof(tx));
    if (!exchange(port, id, length, 0U, &reply)) {
        // The actuator might have started rebooting before we saw its reply.
        say("Reboot unconfirmed. Wait for the motor to restart, then run fault %u %u.\r\n", port, id);
        return;
    }

    // An existing alert can be present in the reboot acknowledgement.
    if ((reply.error & (uint8_t)~DXL_STATUS_ALERT) != 0U || reply.size != 0U) {
        say("Reboot failed. Status reply 0x%02x.\r\n", reply.error);
        return;
    }

    say("Reboot acknowledged for port %u ID %u. Wait for startup, then run fault %u %u.\r\n",
        port, id, port, id);
}

static void read_motor_fault(uint8_t port, uint8_t id) {
    MotorReply reply;
    size_t length = motor_read_packet(id, DXL_HARDWARE_ERROR_STATUS, 1U, tx, sizeof(tx));
    if (!exchange(port, id, length, 1U, &reply)) {
        say("No valid reply reading hardware error status. Check power, port, baud and ID.\r\n");
        return;
    }

    // Bit 7 is the hardware alert. The lower bits describe a request error.
    if ((reply.error & (uint8_t)~DXL_STATUS_ALERT) != 0U || reply.size != 1U) {
        say("Hardware error register unavailable. Status reply 0x%02x.\r\n", reply.error);
        return;
    }

    uint8_t fault = reply.data[0];
    say("Port %u ID %u: Hardware Error Status 0x%02x; packet status 0x%02x.\r\n", port, id, fault, reply.error);
    if (fault == 0U) {
        say("No fault bits are currently set in register 70.\r\n");
        return;
    }

    // Hardware Error Status bits for the XC430-T240BB and 2XC430-W250.
    if (fault & 0x20U) say("0x20: overload.\r\n");
    if (fault & 0x10U) say("0x10: electrical fault or insufficient power.\r\n");
    if (fault & 0x08U) say("0x08: motor encoder fault.\r\n");
    if (fault & 0x04U) say("0x04: overheating.\r\n");
    if (fault & 0x01U) say("0x01: input voltage out of range.\r\n");
}

// Reuse the same packet validation for readback and write acknowledgements.
static bool read_bytes(const MotorJoint *joint, uint16_t address, uint16_t count, uint8_t *data) {
    MotorReply reply;
    size_t length = motor_read_packet(joint->id, address, count, tx, sizeof(tx));
    if (!exchange(joint->port, joint->id, length, count, &reply) || reply.error || reply.size != count)
        return false;
    memcpy(data, reply.data, count);
    return true;
}

static uint32_t read_u32(const uint8_t *data) {
    return (uint32_t)data[0] | ((uint32_t)data[1] << 8) |
           ((uint32_t)data[2] << 16) | ((uint32_t)data[3] << 24);
}

static int32_t read_position(const uint8_t *data) {
    uint32_t raw = read_u32(data);
    return (int32_t)(raw & 0x80000000U ? (int64_t)raw - 4294967296LL : raw);
}

static void encode_u32(uint8_t *data, uint32_t value) {
    for (unsigned byte = 0; byte < 4; byte++) {
        data[byte] = (uint8_t)(value >> (8U * byte));
    }
}

static bool supported_motor(const MotorJoint *joint) {
    MotorReply reply;
    size_t length = motor_packet(joint->id, DXL_PING, NULL, 0U, tx, sizeof(tx));
    if (!exchange(joint->port, joint->id, length, 3U, &reply) || reply.error != 0U) {
        say("Unable to identify the motor. Check port, baud and ID.\r\n");
        return false;
    }
    unsigned model = reply.data[0] | ((unsigned)reply.data[1] << 8);
    if (model != DXL_MODEL_XC430_T240BB && model != DXL_MODEL_2XC430_W250) {
        say("Unsupported motor model %u.\r\n", model);
        return false;
    }
    return true;
}

static bool write_bytes(const MotorJoint *joint, uint16_t address, const uint8_t *data, size_t size) {
    MotorReply reply;
    size_t length = motor_write_packet(joint->id, address, data, size, tx, sizeof(tx));
    if (!exchange(joint->port, joint->id, length, 0U, &reply)) {
        say("Write to register %u unconfirmed. Check motor position and torque before retrying.\r\n", address);
        return false;
    }
    if (reply.error != 0U) {
        say("Motor reported error 0x%02x for register %u.\r\n", reply.error, address);
        return false;
    }
    return true;
}

static void move_joint(unsigned slot, int counts, MoveMode mode) {
    const MotorJoint *joint = &calibration.joint[slot];
    if (!motor_joint_valid(joint)) {
        say("Use set to configure this slot with measured travel limits before moving.\r\n");
        return;
    }
    if (!supported_motor(joint)) {
        return;
    }

    uint8_t modes[2], limits[8], state[7], moving, position[4];
    if (!read_bytes(joint, DXL_DRIVE_MODE, sizeof(modes), modes) ||
        !read_bytes(joint, DXL_MAX_POSITION_LIMIT, sizeof(limits), limits) ||
        !read_bytes(joint, DXL_TORQUE_ENABLE, sizeof(state), state) ||
        !read_bytes(joint, DXL_MOVING, sizeof(moving), &moving) ||
        !read_bytes(joint, DXL_PRESENT_POSITION, sizeof(position), position)) {
        say("Move cancelled: unable to read motor settings and position.\r\n");
        return;
    }

    // Drive Mode bits 2 and 3 select time-based profiles and torque-on-goal.
    if (modes[1] != 3U || (modes[0] & 0x0cU) != 0U) {
        say("Use Position Control Mode, velocity-based profiles and torque-on-goal disabled.\r\n");
        return;
    }
    // The command requires a status packet for each write.
    if (state[4] != 2U || state[6] != 0U || moving != 0U) {
        say("Move requires Status Return Level 2, no hardware error and a stopped motor.\r\n");
        return;
    }

    int32_t current = read_position(position);
    uint32_t high = read_u32(limits);
    uint32_t low = read_u32(limits + 4);
    if (!motor_target_allowed(joint, current) || high > 4095U || low > high ||
        (uint32_t)current < low || (uint32_t)current > high) {
        say("Current position is outside the slot or motor limits.\r\n");
        return;
    }
    int32_t target = mode == MOVE_ABSOLUTE ? counts : current + counts;
    if (mode == MOVE_TOGGLE_ENDPOINTS) {
        if (joint->low != 0U || low != 0U || joint->high > high) {
            say("Toggle requires both 0 and the slot's HIGH within the slot and motor limits.\r\n");
            return;
        }

        // Count a small settling error below HIGH as reaching the endpoint.
        bool at_high = current != 0 && (int32_t)joint->high - current <= MOVE_ENDPOINT_TOLERANCE;
        target = at_high ? 0 : (int32_t)joint->high;
    } else if (mode == MOVE_CALIBRATION_STEP) {
        // Allow the last step to land on the test limit when fewer than four
        // counts remain. Respect both the saved bounds and the motor's bounds.
        int32_t minimum = (uint32_t)joint->low > low ? joint->low : (int32_t)low;
        int32_t maximum = (uint32_t)joint->high < high ? joint->high : (int32_t)high;
        if (target < minimum) {
            target = minimum;
        } else if (target > maximum) {
            target = maximum;
        }

        if (target == current) {
            say("At the current test limit (%ld counts).\r\n", (long)current);
            return;
        }
    }
    if (!motor_target_allowed(joint, target) || (uint32_t)target < low || (uint32_t)target > high) {
        say("Target is outside the slot or motor limits.\r\n");
        return;
    }

    if (target == current) {
        say("Slot %u is already at %ld counts.\r\n", slot, (long)current);
        return;
    }

    // Use the slot's profile, capped for bench movement. Both registers are in RAM.
    uint8_t profile[8];
    uint32_t acceleration = joint->acceleration < MOVE_MAX_ACCELERATION ? joint->acceleration : MOVE_MAX_ACCELERATION;
    uint32_t velocity = joint->velocity < MOVE_MAX_VELOCITY ? joint->velocity : MOVE_MAX_VELOCITY;
    encode_u32(profile, acceleration);
    encode_u32(profile + 4, velocity);
    if (!write_bytes(joint, DXL_PROFILE_ACCELERATION, profile, sizeof(profile))) {
        return;
    }

    uint8_t goal[4];
    if (state[0] == 0U) {
        // Start holding the measured position before commanding any movement.
        const uint8_t torque_on = 1U;
        encode_u32(goal, (uint32_t)current);
        if (!write_bytes(joint, DXL_GOAL_POSITION, goal, sizeof(goal)) ||
            !write_bytes(joint, DXL_TORQUE_ENABLE, &torque_on, sizeof(torque_on))) {
            return;
        }
        if (!read_bytes(joint, DXL_PRESENT_POSITION, sizeof(position), position) ||
            read_position(position) != current) {
            say("Position changed while enabling torque. Check position before moving again.\r\n");
            return;
        }
    }

    encode_u32(goal, (uint32_t)target);
    if (write_bytes(joint, DXL_GOAL_POSITION, goal, sizeof(goal))) {
        say("Slot %u: sent target %ld from %ld counts. Torque stays on to hold position.\r\n",
            slot, (long)target, (long)current);
    }
}

static void inspect_joint(unsigned slot) {
    const MotorJoint *joint = &calibration.joint[slot];
    if (!motor_joint_valid(joint)) { say("Configure this slot first.\r\n"); return; }
    if (!supported_motor(joint)) {
        return;
    }

    uint8_t modes[2], state[7], profile[8], position[4];
    if (!read_bytes(joint, DXL_DRIVE_MODE, sizeof(modes), modes) ||
        !read_bytes(joint, DXL_TORQUE_ENABLE, sizeof(state), state) ||
        !read_bytes(joint, DXL_PROFILE_ACCELERATION, sizeof(profile), profile) ||
        !read_bytes(joint, DXL_PRESENT_POSITION, sizeof(position), position)) {
        say("Inspection incomplete: missing/invalid reply or motor error. No readiness result.\r\n"); return;
    }
    int32_t present_position = read_position(position);
    MotorSettings settings = {.drive_mode=modes[0], .operating_mode=modes[1],
        .torque=state[0], .hardware_error=state[6],
        .acceleration=read_u32(profile), .velocity=read_u32(profile+4),
        .position=present_position};
    say("Mode=%u drive=0x%02x torque=%u error=0x%02x position=%ld velocity=%lu acceleration=%lu\r\n",
        settings.operating_mode, settings.drive_mode, settings.torque, settings.hardware_error,
        (long)settings.position, (unsigned long)settings.velocity, (unsigned long)settings.acceleration);
    uint32_t issues = motor_settings_check(joint, &settings);
    say("Stopped-joint check mask=0x%02lx. 0 means these checks passed, NOT permission to move.\r\n", (unsigned long)issues);
    say("Bits: 1 calibration, 2 mode, 4 profile, 8 auto-torque, 16 torque on, 32 motor error, 64 position.\r\n");
}

static bool calibration_position(const MotorJoint *joint, uint16_t *measured) {
    uint8_t limits[8], moving, position[4];
    if (!read_bytes(joint, DXL_MAX_POSITION_LIMIT, sizeof(limits), limits) ||
        !read_bytes(joint, DXL_MOVING, sizeof(moving), &moving) ||
        !read_bytes(joint, DXL_PRESENT_POSITION, sizeof(position), position)) {
        say("Unable to read motor limits and position.\r\n");
        return false;
    }
    if (moving != 0U) {
        say("Wait for the motor to stop, then try again.\r\n");
        return false;
    }

    int32_t current = read_position(position);
    if (!motor_target_allowed(joint, current) ||
        (uint32_t)current < read_u32(limits + 4) || (uint32_t)current > read_u32(limits)) {
        say("Current position is outside the slot or motor limits.\r\n");
        return false;
    }
    *measured = (uint16_t)current;
    return true;
}

static void calibration_prompt(uint16_t position) {
    const char *point = "LOW";
    if (calibration_stage == CALIBRATION_HOME) {
        point = "HOME";
    } else if (calibration_stage == CALIBRATION_HIGH) {
        point = "HIGH";
    }

    say("Slot %u: set %s. Position %u. +/- jog %d counts, Enter captures, q cancels.\r\n",
        calibration_slot, point, position, CALIBRATION_STEP);
}

static void calibration_start(unsigned slot) {
    const MotorJoint *joint = &calibration.joint[slot];
    if (!motor_joint_valid(joint)) {
        say("Use set SLOT PORT ID LOW HOME HIGH VELOCITY ACCELERATION to configure a safe test range first.\r\n");
        return;
    }
    if (!supported_motor(joint)) {
        return;
    }

    uint8_t modes[2];
    if (!read_bytes(joint, DXL_DRIVE_MODE, sizeof(modes), modes) ||
        modes[1] != 3U || (modes[0] & 0x0cU) != 0U) {
        say("Calibration requires Position Control Mode, velocity-based profiles and torque-on-goal disabled.\r\n");
        return;
    }

    uint16_t position;
    if (!calibration_position(joint, &position)) {
        return;
    }

    pending_joint = *joint;
    calibration_slot = slot;
    calibration_stage = CALIBRATION_LOW;
    calibration_prompt(position);
}

static void calibration_key(uint8_t byte) {
    if (byte == '+' || byte == '-') {
        int step = byte == '+' ? CALIBRATION_STEP : -CALIBRATION_STEP;
        move_joint(calibration_slot, step, MOVE_CALIBRATION_STEP);
        return;
    }
    if (byte == 'q') {
        calibration_stage = CALIBRATION_IDLE;
        say("Calibration cancelled. Previous slot settings kept. Motor stays at its last target.\r\n");
        return;
    }
    if (byte != '\r' && byte != '\n' && byte != '?') {
        return;
    }

    const MotorJoint *joint = &calibration.joint[calibration_slot];
    uint16_t position;
    if (!calibration_position(joint, &position)) {
        return;
    }

    if (byte == '?') {
        calibration_prompt(position);
        return;
    }

    switch (calibration_stage) {
        case CALIBRATION_LOW:
            pending_joint.low = position;
            calibration_stage = CALIBRATION_HOME;
            calibration_prompt(position);
            break;

        case CALIBRATION_HOME:
            if (position < pending_joint.low) {
                say("HOME must be at or above LOW (%u).\r\n", pending_joint.low);
                return;
            }
            pending_joint.home = position;
            calibration_stage = CALIBRATION_HIGH;
            calibration_prompt(position);
            break;

        case CALIBRATION_HIGH:
            pending_joint.high = position;
            if (!motor_joint_valid(&pending_joint)) {
                say("HIGH must be above LOW (%u) and at or above HOME (%u).\r\n",
                    pending_joint.low, pending_joint.home);
                return;
            }
            calibration.joint[calibration_slot] = pending_joint;
            calibration_stage = CALIBRATION_IDLE;
            say("Slot %u saved in RAM: LOW %u HOME %u HIGH %u. Use backup to copy settings.\r\n",
                calibration_slot, pending_joint.low, pending_joint.home, pending_joint.high);
            break;

        case CALIBRATION_IDLE:
            break;
    }
}

static void command(char *text) {
    char *word[11];
    unsigned count = 0;
    char *context = NULL;
    for (char *p = strtok_r(text, " \t", &context); p; p = strtok_r(NULL, " \t", &context)) {
        if (count == 11) { say("Too many arguments. Type help.\r\n"); return; }
        word[count++] = p;
    }
    if (!count) return;
    if (count == 1 && !strcmp(word[0], "help")) {
        say("Motor menu: status, baud, ping, position, fault, reboot, inspect, move, set, cal, show, clear, backup, preview. Ctrl+] exits to ears.\r\n");
        say("set SLOT PORT ID LOW HOME HIGH VELOCITY ACCELERATION (raw motor units)\r\n");
        say("cal SLOT: jog and capture LOW, HOME and HIGH within the configured test range.\r\n");
        say("move SLOT STEP: relative move of -16..-1 or +1..+16 counts on a configured slot.\r\n");
        say("move max SLOT ID: toggle between 0 and the slot's HIGH position.\r\n");
        say("move absolute PORT ID COUNT: use the matching slot's travel limits.\r\n");
        say("ping PORT ID | position PORT ID | fault PORT ID | reboot PORT ID (ports 0-3 are J2-J5).\r\n");
        say("clear SLOT | show SLOT | inspect SLOT\r\n");
        say("baud PORT RATE (9600, 57600, 115200 or 1000000). Settings are in RAM.\r\n");
        say("preview FIRST SHOULDER_A SHOULDER_B ROTATION ELBOW OTHER_ELBOW CYCLES (FIRST=0 or 4, cycles=1..5)\r\n");
        return;
    }
    if (count == 1 && !strcmp(word[0], "status")) {
        say("Calibration in RAM: %s. Type help for movement commands.\r\n",
            motor_calibration_valid(&calibration) ? "configured" : "unset");
        for (uint8_t port = 0; port < MOTOR_PORT_COUNT; port++) {
            say("Port %u: J%u at %lu baud\r\n", port, port + 2U, (unsigned long)motor_uart_get_baud(port));
        }
        return;
    }
    if (count == 1 && !strcmp(word[0], "backup")) {
        if (!motor_calibration_valid(&calibration)) {
            say("No valid calibration to back up.\r\n"); return;
        }
        say("Backup of CURRENT RAM settings, including unsaved edits. Copy only commands between markers.\r\n");
        say("Restore one line at a time in motor menu; wait for each reply. Review each slot with show.\r\n");
        say("BEGIN CALIBRATION COMMANDS\r\n");
        /* Clear first so swapped ID assignments don't conflict during restore. */
        for (unsigned slot = 0; slot < MOTOR_JOINTS; slot++) say("clear %u\r\n", slot);
        for (unsigned slot = 0; slot < MOTOR_JOINTS; slot++) {
            char text[INPUT_SIZE];
            if (calibration.joint[slot].configured &&
                motor_joint_command(slot, &calibration.joint[slot], text, sizeof(text)))
                say("%s\r\n", text);
        }
        say("END CALIBRATION COMMANDS\r\n");
        say("Keep a copy of this backup. Restore can be repeated after reboot.\r\n");
        return;
    }
    if (count == 3 && !strcmp(word[0], "baud")) {
        uint32_t port, baud;
        if (!number(word[1], MOTOR_PORT_COUNT - 1U, &port) ||
            !number(word[2], 1000000U, &baud) || !motor_uart_set_baud((uint8_t)port, baud)) {
            say("Use baud PORT RATE: 9600, 57600, 115200 or 1000000.\r\n");
        } else {
            say("Port %lu now uses %lu baud on the STM32.\r\n", (unsigned long)port, (unsigned long)baud);
        }
        return;
    }
    if (!strcmp(word[0], "cal")) {
        uint32_t slot;
        if (count != 2 || !number(word[1], MOTOR_JOINTS - 1U, &slot)) {
            say("Use cal SLOT (0..7).\r\n");
            return;
        }
        calibration_start((unsigned)slot);
        return;
    }

    if (count >= 2 && !strcmp(word[0], "move") && !strcmp(word[1], "absolute")) {
        uint32_t port, id, target;
        if (count != 5 || !number(word[2], MOTOR_PORT_COUNT - 1U, &port) ||
            !number(word[3], 252U, &id) || !number(word[4], 4095U, &target)) {
            say("Use move absolute PORT ID COUNT. Count must be 0..4095.\r\n");
            return;
        }

        for (unsigned slot = 0; slot < MOTOR_JOINTS; slot++) {
            const MotorJoint *joint = &calibration.joint[slot];
            if (joint->configured && joint->port == port && joint->id == id) {
                move_joint(slot, (int)target, MOVE_ABSOLUTE);
                return;
            }
        }
        say("No slot matches this port and ID. Use set with measured travel limits first.\r\n");
        return;
    }

    if (count >= 2 && !strcmp(word[0], "move") && !strcmp(word[1], "max")) {
        uint32_t slot;
        uint32_t id;
        if (count != 4 || !number(word[2], MOTOR_JOINTS - 1U, &slot) || !number(word[3], 252U, &id)) {
            say("Use move max SLOT ID.\r\n");
            return;
        }

        const MotorJoint *joint = &calibration.joint[slot];
        if (!joint->configured || joint->id != id) {
            say("Slot %lu is unset or its saved motor ID does not match. Check show SLOT.\r\n", (unsigned long)slot);
            return;
        }

        move_joint(slot, 0, MOVE_TOGGLE_ENDPOINTS);
        return;
    }

    if (!strcmp(word[0], "move")) {
        uint32_t slot;
        uint32_t magnitude;
        if (count != 3 || !number(word[1], MOTOR_JOINTS - 1U, &slot)) {
            say("Use move SLOT STEP, with a nonzero signed step up to %d counts.\r\n", MOVE_MAX_STEP);
            return;
        }
        bool reverse = word[2][0] == '-';
        const char *step_text = word[2] + (reverse || word[2][0] == '+');
        if (*step_text < '0' || *step_text > '9' ||
            !number(step_text, MOVE_MAX_STEP, &magnitude) || magnitude == 0U) {
            say("Step must be -16..-1 or +1..+16 counts.\r\n");
            return;
        }
        move_joint(slot, reverse ? -(int)magnitude : (int)magnitude, MOVE_RELATIVE);
        return;
    }
    uint32_t v[8] = {0};
    for (unsigned i = 1; i < count; i++) {
        if (i > 8 || !number(word[i], 32767, &v[i-1])) { say("Invalid numeric argument. Type help.\r\n"); return; }
    }
    if (count == 8 && !strcmp(word[0], "preview")) {
        if ((v[0] != 0 && v[0] != 4) || v[6] < 1 || v[6] > 5) {
            say("Use first slot 0 or 4 and 1..5 cycles.\r\n"); return;
        }
        MotorWave wave = {.first_slot = v[0], .cycles = v[6],
            .raised = {v[1], v[2], v[3], v[4]}, .elbow_other = v[5]};
        if (!motor_wave_valid(&calibration, &wave)) {
            say("Preview rejected: configure all four joints, keep targets within limits, and use distinct elbow targets.\r\n"); return;
        }
        say("PREVIEW ONLY. No movement. Slots: shoulder A, shoulder B, rotation, elbow. Raw counts.\r\n");
        for (unsigned step = 0; step < motor_wave_steps(&wave); step++) {
            uint16_t target[4];
            if (!motor_wave_target(&calibration, &wave, step, target)) return;
            say("Step %u: %u %u %u %u%s\r\n", step, target[0], target[1], target[2], target[3],
                step == motor_wave_steps(&wave) - 1 ? " (return home)" : "");
        }
        say("Preview is not saved. Check the whole path on the arm; limits alone do not catch collisions.\r\n");
        return;
    }
    if (count == 2 && !strcmp(word[0], "inspect") && v[0] < MOTOR_JOINTS) {
        inspect_joint(v[0]); return;
    }
    if (count == 9 && !strcmp(word[0], "set")) {
        if (v[0] >= MOTOR_JOINTS || v[1] >= MOTOR_PORT_COUNT || v[2] > 252) {
            say("Slot, port or ID out of range.\r\n");
            return;
        }
        MotorCalibration proposed = calibration;
        proposed.joint[v[0]] = (MotorJoint){.configured = true, .port = v[1], .id = v[2],
            .low = v[3], .home = v[4], .high = v[5], .velocity = v[6], .acceleration = v[7]};
        if (!motor_calibration_valid(&proposed)) { say("Invalid limits/profile or duplicate ID on the same port.\r\n"); return; }
        calibration = proposed;
        say("Joint settings updated in RAM. Use backup to copy them.\r\n");
        return;
    }
    if (count == 2 && v[0] < MOTOR_JOINTS && !strcmp(word[0], "clear")) {
        // Clear just the selected joint.
        memset(&calibration.joint[v[0]], 0, sizeof(MotorJoint));
        say("Joint cleared in RAM.\r\n"); return;
    }
    if (count == 2 && v[0] < MOTOR_JOINTS && !strcmp(word[0], "show")) {
        const MotorJoint *j = &calibration.joint[v[0]];
        say("Slot %lu: set=%u port=%u id=%u low=%u home=%u high=%u velocity=%lu acceleration=%lu\r\n",
            (unsigned long)v[0], j->configured, j->port, j->id, j->low, j->home, j->high,
            (unsigned long)j->velocity, (unsigned long)j->acceleration);
        return;
    }
    bool reboot = !strcmp(word[0], "reboot");
    if (reboot || !strcmp(word[0], "fault")) {
        if (count != 3 || v[0] >= MOTOR_PORT_COUNT || v[1] > 252U) {
            say("Use %s PORT ID (ports 0-3, IDs 0-252).\r\n", word[0]);
        } else if (reboot) {
            reboot_motor((uint8_t)v[0], (uint8_t)v[1]);
        } else {
            read_motor_fault((uint8_t)v[0], (uint8_t)v[1]);
        }
        return;
    }
    bool ping = !strcmp(word[0], "ping"), position = !strcmp(word[0], "position");
    if (count == 3 && (ping || position) && v[0] < MOTOR_PORT_COUNT && v[1] <= 252) {
        size_t n = ping ? motor_packet(v[1], DXL_PING, NULL, 0, tx, sizeof(tx)) :
                          motor_read_packet(v[1], DXL_PRESENT_POSITION, 4, tx, sizeof(tx));
        MotorReply reply;
        if (!exchange(v[0], v[1], n, ping ? 3U : 4U, &reply)) { say("No valid reply. Check port, baud and ID.\r\n"); return; }
        if (reply.error) { say("Motor error byte: 0x%02x\r\n", reply.error); return; }
        if (ping && reply.size == 3) {
            say("Motor ID %lu: model=%u firmware=%u\r\n", (unsigned long)v[1],
                reply.data[0] | ((unsigned)reply.data[1] << 8), reply.data[2]); return;
        }
        if (position && reply.size == 4) {
            uint32_t raw = 0;
            for (unsigned i = 0; i < 4; i++) raw |= (uint32_t)reply.data[i] << (8*i);
            int64_t signed_position = raw & 0x80000000U ? (int64_t)raw - 4294967296LL : raw;
            say("Present position: %ld counts\r\n", (long)signed_position); return;
        }
        say("Reply had an unexpected data length.\r\n"); return;
    }
    say("Unknown command or wrong arguments. Type help.\r\n");
}

static void motor_task(void *argument) {
    (void)argument;
    bool previous_was_cr = false;
    for (;;) {
        uint8_t byte;
        if (osMessageQueueGet(input_queue, &byte, NULL, osWaitForever) != osOK) continue;
        if (byte == MOTOR_MENU_ENTER) {
            line_size = 0; line_overflow = false;
            char help[] = "help"; command(help); continue;
        }
        if (byte == MOTOR_MENU_EXIT) {
            line_size = 0;
            line_overflow = false;
            previous_was_cr = false;
            if (calibration_stage != CALIBRATION_IDLE) {
                calibration_key('q');
            }
            say("Left motor menu.\r\n");
            continue;
        }

        // A CRLF pair is one Enter, including the Enter that starts calibration.
        bool skip_lf = byte == '\n' && previous_was_cr;
        previous_was_cr = byte == '\r';
        if (skip_lf) {
            continue;
        }
        if (calibration_stage != CALIBRATION_IDLE) {
            calibration_key(byte);
            continue;
        }
        if (byte == '\r' || byte == '\n') {
            if (line_overflow) say("Line too long. Nothing executed.\r\n");
            else if (line_size) { line[line_size] = 0; command(line); }
            line_size = 0; line_overflow = false;
        } else if (byte == 8 || byte == 127) {
            if (line_size && !line_overflow) line_size--;
        } else if (byte >= 32 && byte < 127) {
            if (line_size < sizeof(line) - 1 && !line_overflow) line[line_size++] = byte;
            else line_overflow = true;
        }
    }
}

void motor_task_init(void) {
    if (motor_handle) return;
    input_queue = osMessageQueueNew(INPUT_SIZE, sizeof(uint8_t), NULL);
    output_queue = osMessageQueueNew(8, REPLY_SIZE, NULL);
    if (!input_queue || !output_queue) { Error_Handler(); return; }
    const osThreadAttr_t attr = {.name = "motor_task", .priority = osPriorityBelowNormal, .stack_size = 4096};
    motor_handle = osThreadNew(motor_task, NULL, &attr);
    if (!motor_handle) Error_Handler();
}
