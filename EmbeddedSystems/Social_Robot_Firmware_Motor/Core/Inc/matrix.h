#ifndef MATRIX_H
#define MATRIX_H

#include <stdbool.h>
#include <stdint.h>

#include "display.h"

enum {
    MATRIX_ROW_PAIRS = DISPLAY_HEIGHT / 2,
    MATRIX_COLOR_BITS = 4
};

// Pixel bits are R1, G1, B1, R2, G2, B2, from least to most significant
typedef struct {
    uint8_t plane[MATRIX_COLOR_BITS][DISPLAY_WIDTH];
    uint8_t plane_change_mask;
} MatrixRow;

// Information needed to display one group of identical PWM planes
typedef struct {
    unsigned next_plane;
    uint32_t on_us;
} MatrixPulse;

// GPIO and the 1 MHz TIM2 time base are initialized by the application
bool Matrix_Init(void);
void Matrix_Blank(void);

// Shift and latch one group of planes while the panel is blank
MatrixPulse Matrix_PreparePulse(unsigned row, const MatrixRow *data, unsigned first_plane);

// Turn on the LEDs for the data that was just latched
void Matrix_EnableOutput(void);

#endif
