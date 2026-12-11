#ifndef MOTOR_UART_H
#define MOTOR_UART_H

#include "motor_driver.h"

// Logical port 0 through 3 corresponds to Board 2 connectors J2 through J5.
#define MOTOR_DEFAULT_BAUD 57600U

// Baud changes the STM32 receiver only. It never reconfigures a motor.
bool motor_uart_set_baud(uint8_t port, uint32_t baud);
uint32_t motor_uart_get_baud(uint8_t port);

// Only the motor task owns these buses.
bool motor_uart_exchange(uint8_t port, uint8_t id, const uint8_t *request,
                         size_t request_size, size_t expected_size, MotorReply *reply);

#endif
