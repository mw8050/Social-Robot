#ifndef MOTOR_DRIVER_H
#define MOTOR_DRIVER_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

/* Keep the packet code separate from the board so we can test it on a laptop. */
#define MOTOR_PACKET_MAX 192U
#define MOTOR_JOINTS 8U
#define MOTOR_PORT_COUNT 4U
#define MOTOR_RECORD_SIZE 208U
#define MOTOR_RECORD_BODY 192U

typedef struct {
    uint8_t id;
    uint8_t port;
    bool configured;
    uint16_t low;
    uint16_t home;
    uint16_t high;
    uint32_t velocity;
    uint32_t acceleration;
} MotorJoint;

typedef struct {
    MotorJoint joint[MOTOR_JOINTS];
} MotorCalibration;

typedef struct {
    uint8_t id;
    uint8_t error;
    uint8_t data[MOTOR_PACKET_MAX];
    size_t size;
} MotorReply;

/* Feed one received byte at a time. Reset at the start of each transaction.
 * The caller owns the deadline; this parser never waits or touches hardware. */
typedef struct {
    uint8_t bytes[MOTOR_PACKET_MAX];
    size_t size;
} MotorStream;
void motor_stream_reset(MotorStream *stream);
bool motor_stream_feed(MotorStream *stream, uint8_t byte, uint8_t expected_id,
                       MotorReply *reply);

uint16_t motor_crc(const uint8_t *bytes, size_t size);
size_t motor_packet(uint8_t id, uint8_t instruction, const uint8_t *data,
                    size_t size, uint8_t *out, size_t capacity);
bool motor_reply(const uint8_t *packet, size_t size, uint8_t expected_id,
                 MotorReply *reply);
size_t motor_read_packet(uint8_t id, uint16_t address, uint16_t count,
                         uint8_t *out, size_t capacity);
size_t motor_write_packet(uint8_t id, uint16_t address, const uint8_t *data,
                          size_t size, uint8_t *out, size_t capacity);

/* Format one configured joint as a terminal set command. No newline.
 * On failure the output is empty, never a truncated command. */
bool motor_joint_command(unsigned slot, const MotorJoint *joint, char *out, size_t capacity);
bool motor_joint_valid(const MotorJoint *joint);
bool motor_calibration_valid(const MotorCalibration *calibration);
bool motor_target_allowed(const MotorJoint *joint, int32_t target);
bool motor_record_make(const MotorCalibration *calibration, uint32_t sequence,
                       uint8_t out[MOTOR_RECORD_SIZE]);
bool motor_record_read(const uint8_t record[MOTOR_RECORD_SIZE],
                       MotorCalibration *calibration, uint32_t *sequence);
/* Returns -1 if neither copy is usable, otherwise 0 or 1. */
int motor_record_choose(const uint8_t *a, const uint8_t *b,
                        MotorCalibration *calibration, uint32_t *sequence);

/* One arm uses four consecutive slots: shoulder A, shoulder B, rotation, elbow.
 * This only plans targets. It does not transmit, enable torque, or time motion. */
typedef struct {
    uint8_t first_slot;
    uint8_t cycles;
    uint16_t raised[4];
    uint16_t elbow_other;
} MotorWave;
bool motor_wave_valid(const MotorCalibration *calibration, const MotorWave *wave);
unsigned motor_wave_steps(const MotorWave *wave);
bool motor_wave_target(const MotorCalibration *calibration, const MotorWave *wave,
                       unsigned step, uint16_t target[4]);

/* Settings readback for a stopped, configured joint. This is only a precheck,
 * not permission to move: freshness, model, direction and collisions are separate. */
typedef struct {
    uint8_t operating_mode, drive_mode, torque, hardware_error;
    uint32_t velocity, acceleration;
    int32_t position;
} MotorSettings;
enum {
    MOTOR_CHECK_CALIBRATION = 1U, MOTOR_CHECK_MODE = 2U,
    MOTOR_CHECK_PROFILE = 4U, MOTOR_CHECK_AUTO_TORQUE = 8U,
    MOTOR_CHECK_TORQUE = 16U, MOTOR_CHECK_ERROR = 32U,
    MOTOR_CHECK_POSITION = 64U, MOTOR_CHECK_MISSING = 128U
};
uint32_t motor_settings_check(const MotorJoint *joint, const MotorSettings *settings);

// The face task routes USB bytes; only the motor task processes them.
#define MOTOR_MENU_ENTER 0x1cU
#define MOTOR_MENU_EXIT  0x1dU
void motor_task_init(void);
void motor_terminal_receive(uint8_t byte);
uint32_t motor_terminal_space(void);
void motor_terminal_flush(void);

#endif
