/* DYNAMIXEL Protocol 2.0 packets and saved arm settings.
 * Reference: https://emanual.robotis.com/docs/en/dxl/protocol2/
 * No board pins or guessed motor IDs belong in this file.
 */
#include "motor_driver.h"
#include <string.h>
#include <stdio.h>

static void put16(uint8_t *p, uint16_t v) { p[0] = v; p[1] = v >> 8; }
static uint16_t get16(const uint8_t *p) { return p[0] | ((uint16_t)p[1] << 8); }
static void put32(uint8_t *p, uint32_t v) {
    for (unsigned i = 0; i < 4; i++) p[i] = (uint8_t)(v >> (8 * i));
}
static uint32_t get32(const uint8_t *p) {
    uint32_t value = 0;
    for (unsigned i = 0; i < 4; i++) value |= (uint32_t)p[i] << (8 * i);
    return value;
}

uint16_t motor_crc(const uint8_t *bytes, size_t size) {
    uint16_t crc = 0;
    for (size_t i = 0; i < size; i++) {
        crc ^= (uint16_t)bytes[i] << 8;
        for (unsigned bit = 0; bit < 8; bit++) {
            uint32_t shifted = (uint32_t)crc << 1;
            if ((crc & 0x8000U) != 0U) {
                shifted ^= 0x8005U;
            }
            crc = (uint16_t)shifted;
        }
    }
    return crc;
}

size_t motor_packet(uint8_t id, uint8_t instruction, const uint8_t *data,
                    size_t size, uint8_t *out, size_t capacity) {
    if (!out || (size && !data) || size > 128 || capacity < 10 || id > 252) return 0;
    /* This driver only sends to a known ID. No broadcast movement commands. */
    const uint8_t header[] = {255, 255, 253, 0};
    memcpy(out, header, 4);
    out[4] = id;
    size_t n = 7;
    for (size_t i = 0; i <= size; i++) {
        if (n + 3 > capacity) return 0;
        out[n++] = i == 0 ? instruction : data[i - 1];
        if (n >= 10 && out[n-3] == 255 && out[n-2] == 255 && out[n-1] == 253) {
            if (n + 3 > capacity) return 0;
            out[n++] = 253; /* Escape anything that looks like a header. */
        }
    }
    put16(out + 5, (uint16_t)(n - 7 + 2));
    put16(out + n, motor_crc(out, n));
    return n + 2;
}

bool motor_reply(const uint8_t *packet, size_t size, uint8_t expected_id,
                 MotorReply *reply) {
    if (!packet || !reply || expected_id > 252 || size < 11 || size > MOTOR_PACKET_MAX) return false;
    if (memcmp(packet, "\xff\xff\xfd\x00", 4) || packet[4] != expected_id) return false;
    if ((size_t)get16(packet + 5) + 7 != size || get16(packet + size - 2) != motor_crc(packet, size - 2)) return false;
    uint8_t body[MOTOR_PACKET_MAX];
    size_t n = 0;
    for (size_t i = 7; i < size - 2; i++) {
        body[n++] = packet[i];
        if (n >= 3 && body[n-3] == 255 && body[n-2] == 255 && body[n-1] == 253) {
            if (i + 1 >= size - 2 || packet[i + 1] != 253) return false;
            i++;
        }
    }
    if (n < 2 || body[0] != 0x55) return false;
    reply->id = expected_id;
    reply->error = body[1]; /* Keep device errors visible to the caller. */
    reply->size = n - 2;
    memcpy(reply->data, body + 2, reply->size);
    return true;
}

size_t motor_read_packet(uint8_t id, uint16_t address, uint16_t count,
                         uint8_t *out, size_t capacity) {
    if (!count || count > 128) return 0;
    uint8_t data[4];
    put16(data, address); put16(data + 2, count);
    return motor_packet(id, 2, data, sizeof(data), out, capacity);
}

size_t motor_write_packet(uint8_t id, uint16_t address, const uint8_t *data,
                          size_t size, uint8_t *out, size_t capacity) {
    if (!data || !size || size > 126) return 0;
    uint8_t parameters[128];
    put16(parameters, address);
    memcpy(parameters + 2, data, size);
    return motor_packet(id, 3, parameters, size + 2, out, capacity);
}

bool motor_joint_valid(const MotorJoint *j) {
    return j && j->configured && j->id <= 252 && j->port < MOTOR_PORT_COUNT &&
           j->low < j->high && j->high <= 4095 && j->home >= j->low &&
           j->home <= j->high && j->velocity > 0 && j->velocity <= 1023 &&
           j->acceleration > 0 && j->acceleration <= 32767;
}

bool motor_calibration_valid(const MotorCalibration *c) {
    if (!c) return false;
    unsigned count = 0;
    for (unsigned i = 0; i < MOTOR_JOINTS; i++) {
        const MotorJoint *j = &c->joint[i];
        if (!j->configured) continue;
        if (!motor_joint_valid(j)) return false;
        count++;
        for (unsigned k = 0; k < i; k++)
            if (c->joint[k].configured && c->joint[k].port == j->port && c->joint[k].id == j->id) return false;
    }
    return count > 0;
}

bool motor_target_allowed(const MotorJoint *j, int32_t target) {
    return motor_joint_valid(j) && target >= j->low && target <= j->high;
}

static uint32_t record_crc(const uint8_t *p, size_t n) {
    uint32_t crc = 0xffffffffU;
    for (size_t i = 0; i < n; i++) {
        crc ^= p[i];
        for (unsigned bit = 0; bit < 8; bit++) crc = (crc >> 1) ^ ((crc & 1) ? 0xedb88320U : 0);
    }
    return ~crc;
}

bool motor_record_make(const MotorCalibration *c, uint32_t sequence, uint8_t out[MOTOR_RECORD_SIZE]) {
    if (!out || !motor_calibration_valid(c)) return false;
    memset(out, 0, MOTOR_RECORD_SIZE);
    memcpy(out, "ARM1", 4);
    put32(out + 4, 1); put32(out + 8, sequence); put32(out + 12, MOTOR_JOINTS);
    for (unsigned i = 0; i < MOTOR_JOINTS; i++) {
        const MotorJoint *j = &c->joint[i];
        if (!j->configured) continue;
        uint8_t *p = out + 16 + 20*i;
        p[0] = 1; p[1] = j->port; p[2] = j->id;
        put16(p + 4, j->low); put16(p + 6, j->home); put16(p + 8, j->high);
        put32(p + 12, j->velocity); put32(p + 16, j->acceleration);
    }
    put32(out + 176, record_crc(out, 176));
    /* Last flash quadword is written only after the rest succeeds. */
    memcpy(out + 192, "ARM-SAVE-COMMIT!", 16);
    return true;
}

bool motor_record_read(const uint8_t r[MOTOR_RECORD_SIZE], MotorCalibration *c, uint32_t *sequence) {
    if (!r || !c || !sequence || memcmp(r, "ARM1", 4) || get32(r+4) != 1 ||
        get32(r+12) != MOTOR_JOINTS || memcmp(r+192, "ARM-SAVE-COMMIT!", 16) ||
        get32(r+176) != record_crc(r, 176)) return false;
    MotorCalibration temp = {0};
    for (unsigned i = 0; i < MOTOR_JOINTS; i++) {
        const uint8_t *p = r + 16 + 20*i;
        if (p[0] > 1) return false;
        MotorJoint *j = &temp.joint[i];
        j->configured = p[0] != 0; j->port = p[1]; j->id = p[2];
        j->low = get16(p+4); j->home = get16(p+6); j->high = get16(p+8);
        j->velocity = get32(p+12); j->acceleration = get32(p+16);
    }
    if (!motor_calibration_valid(&temp)) return false;
    *c = temp; *sequence = get32(r+8);
    return true;
}

int motor_record_choose(const uint8_t *a, const uint8_t *b, MotorCalibration *c, uint32_t *seq) {
    if (!c || !seq) return -1;
    MotorCalibration ca, cb;
    uint32_t sa = 0, sb = 0;
    bool va = motor_record_read(a, &ca, &sa), vb = motor_record_read(b, &cb, &sb);
    if (!va && !vb) return -1;
    bool use_b = vb && (!va || (sb != sa && (uint32_t)(sb - sa) < 0x80000000U));
    *c = use_b ? cb : ca; *seq = use_b ? sb : sa;
    return use_b ? 1 : 0;
}

/* Lift, alternate the elbow, then return all four joints to their saved home.
 * A later motion runner must wait for each pose to settle, with a timeout.
 * Endpoint checks do not prove that the path is free of collisions. */
unsigned motor_wave_steps(const MotorWave *wave) {
    if (!wave || wave->cycles < 1 || wave->cycles > 5) return 0;
    return 2U * wave->cycles + 2U;
}

bool motor_wave_valid(const MotorCalibration *calibration, const MotorWave *wave) {
    if (!calibration || !wave || !motor_wave_steps(wave) ||
        (wave->first_slot != 0 && wave->first_slot != 4) ||
        !motor_calibration_valid(calibration)) return false;
    for (unsigned i = 0; i < 4; i++) {
        const MotorJoint *joint = &calibration->joint[wave->first_slot + i];
        if (!motor_target_allowed(joint, wave->raised[i])) return false;
    }
    return wave->elbow_other != wave->raised[3] &&
           motor_target_allowed(&calibration->joint[wave->first_slot + 3], wave->elbow_other);
}

bool motor_wave_target(const MotorCalibration *calibration, const MotorWave *wave,
                       unsigned step, uint16_t target[4]) {
    if (!target || !motor_wave_valid(calibration, wave) ||
        step >= motor_wave_steps(wave)) return false;
    for (unsigned i = 0; i < 4; i++)
        target[i] = step == motor_wave_steps(wave) - 1 ?
            calibration->joint[wave->first_slot + i].home : wave->raised[i];
    if (step < motor_wave_steps(wave) - 1 && (step & 1U))
        target[3] = wave->elbow_other;
    return true;
}

void motor_stream_reset(MotorStream *stream) {
    if (stream) stream->size = 0;
}

bool motor_stream_feed(MotorStream *stream, uint8_t byte, uint8_t expected_id,
                       MotorReply *reply) {
    if (!stream || !reply || expected_id > 252) return false;
    /* Sliding window bounds memory even if the line produces endless noise. */
    if (stream->size >= sizeof(stream->bytes)) {
        memmove(stream->bytes, stream->bytes + 1, sizeof(stream->bytes) - 1);
        stream->size = sizeof(stream->bytes) - 1;
    }
    stream->bytes[stream->size++] = byte;
    /* Try every possible start, so a corrupt length cannot hide a later reply.
     * motor_reply checks length, CRC, ID, status instruction and byte stuffing. */
    for (size_t start = 0; start + 11 <= stream->size; start++) {
        const uint8_t *packet = stream->bytes + start;
        if (packet[0] != 255 || packet[1] != 255 || packet[2] != 253 || packet[3] != 0)
            continue;
        if (motor_reply(packet, stream->size - start, expected_id, reply)) {
            stream->size = 0;
            return true;
        }
    }
    return false;
}

uint32_t motor_settings_check(const MotorJoint *joint, const MotorSettings *settings) {
    if (!settings) return MOTOR_CHECK_MISSING;
    uint32_t problems = 0;
    if (!motor_joint_valid(joint)) problems |= MOTOR_CHECK_CALIBRATION;
    if (settings->operating_mode != 3) problems |= MOTOR_CHECK_MODE;
    if ((settings->drive_mode & 4U) || !settings->velocity || !settings->acceleration ||
        !joint || settings->velocity != joint->velocity || settings->acceleration != joint->acceleration)
        problems |= MOTOR_CHECK_PROFILE;
    if (settings->drive_mode & 8U) problems |= MOTOR_CHECK_AUTO_TORQUE;
    if (settings->torque != 0) problems |= MOTOR_CHECK_TORQUE;
    if (settings->hardware_error) problems |= MOTOR_CHECK_ERROR;
    if (!motor_target_allowed(joint, settings->position)) problems |= MOTOR_CHECK_POSITION;
    return problems;
}

bool motor_joint_command(unsigned slot, const MotorJoint *joint, char *out, size_t capacity) {
    if (!out || !capacity) return false;
    out[0] = 0;
    if (slot >= MOTOR_JOINTS || !motor_joint_valid(joint)) return false;
    int length = snprintf(out, capacity, "set %u %u %u %u %u %u %lu %lu",
        slot, joint->port, joint->id, joint->low, joint->home, joint->high,
        (unsigned long)joint->velocity, (unsigned long)joint->acceleration);
    if (length < 0 || (size_t)length >= capacity) { out[0] = 0; return false; }
    return true;
}
