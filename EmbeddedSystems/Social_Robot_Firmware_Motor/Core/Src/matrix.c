#include "matrix.h"

#include <stdbool.h>
#include <stdint.h>

#include "main.h"

#pragma GCC optimize ("O2")

#define BIT(n) (UINT32_C(1) << (n))
#define ROW_ADDR_MASK (A_Pin | B_Pin | C_Pin | D_Pin | E_Pin)
#define COLOR_B_MASK (R1_Pin | G1_Pin | B1_Pin | R2_Pin)
#define COLOR_C_MASK (G2_Pin | B2_Pin)

enum {
    LSB_ON_US = 8,
    ROW_ADDRESS_SETTLE_US = 2,
    RGB_STATES = 64
};

typedef struct {
    uint32_t port_b;
    uint32_t port_c;
} ColorOutput;

static ColorOutput color_output[RGB_STATES];
static uint32_t row_address[MATRIX_ROW_PAIRS];

static uint32_t bsrr_value(uint32_t mask, uint32_t high)
{
    return high | ((mask & ~high) << 16);
}

static void build_output_tables(void)
{
    // Bits 0 through 5 are R1, G1, B1, R2, G2, B2
    for (uint32_t rgb = 0; rgb < RGB_STATES; ++rgb) {
        uint32_t port_b = ((rgb & BIT(0)) != 0u ? R1_Pin : 0u) |
                          ((rgb & BIT(1)) != 0u ? G1_Pin : 0u) |
                          ((rgb & BIT(2)) != 0u ? B1_Pin : 0u) |
                          ((rgb & BIT(3)) != 0u ? R2_Pin : 0u);
        uint32_t port_c = ((rgb & BIT(4)) != 0u ? G2_Pin : 0u) |
                          ((rgb & BIT(5)) != 0u ? B2_Pin : 0u);
        color_output[rgb].port_b = bsrr_value(COLOR_B_MASK, port_b);
        color_output[rgb].port_c = bsrr_value(COLOR_C_MASK, port_c);
    }

    for (uint32_t row = 0; row < MATRIX_ROW_PAIRS; ++row) {
        uint32_t high = ((row & BIT(0)) != 0u ? A_Pin : 0u) |
                        ((row & BIT(1)) != 0u ? B_Pin : 0u) |
                        ((row & BIT(2)) != 0u ? C_Pin : 0u) |
                        ((row & BIT(3)) != 0u ? D_Pin : 0u) |
                        ((row & BIT(4)) != 0u ? E_Pin : 0u);
        row_address[row] = bsrr_value(ROW_ADDR_MASK, high);
    }
}

static inline void edge_delay(void)
{
    // Software setup and hold delays at the board's 32 MHz clock
    __NOP();
    __NOP();
    __NOP();
    __NOP();
    __NOP();
    __NOP();
    __NOP();
    __NOP();
}

static void wait_us(uint32_t duration_us)
{
    const uint32_t start = TIM2->CNT;
    while ((uint32_t)(TIM2->CNT - start) < duration_us) {
    }
}

static inline void write_rgb(unsigned rgb)
{
    R1_GPIO_Port->BSRR = color_output[rgb].port_b;
    G2_GPIO_Port->BSRR = color_output[rgb].port_c;
}

bool Matrix_Init(void)
{
    Matrix_Blank();
    CLK_GPIO_Port->BSRR = (uint32_t)CLK_Pin << 16;
    LAT_GPIO_Port->BSRR = (uint32_t)LAT_Pin << 16;
    build_output_tables();
    write_rgb(0);
    return (TIM2->CR1 & TIM_CR1_CEN) != 0u;
}

void Matrix_Blank(void)
{
    OE_GPIO_Port->BSRR = OE_Pin;
}

MatrixPulse Matrix_PreparePulse(
    unsigned row,
    const MatrixRow *data,
    unsigned first_plane
)
{
    // The caller has already blanked the panel. Shift one value per column.
    const uint8_t *pixels = data->plane[first_plane];
    for (unsigned x = 0; x < DISPLAY_WIDTH; ++x) {
        write_rgb(pixels[x]);
        edge_delay();
        CLK_GPIO_Port->BSRR = CLK_Pin;
        edge_delay();
        CLK_GPIO_Port->BSRR = (uint32_t)CLK_Pin << 16;
    }

    // Set the row address before latching the first plane for this row pair
    // Additional planes use the same address
    write_rgb(0);
    if (first_plane == 0) {
        A_GPIO_Port->BSRR = row_address[row];
        wait_us(ROW_ADDRESS_SETTLE_US);
    }

    // Copy the shifted data into the panel's output latch
    LAT_GPIO_Port->BSRR = LAT_Pin;
    edge_delay();
    LAT_GPIO_Port->BSRR = (uint32_t)LAT_Pin << 16;
    edge_delay();

    // Skip consecutive planes that have the same data already in the latch
    unsigned next_plane = first_plane + 1u;
    while (next_plane < MATRIX_COLOR_BITS &&
           (data->plane_change_mask & BIT(next_plane)) == 0u) {
        ++next_plane;
    }

    // Add the on-times for the group. Each plane has twice the
    // on-time of the previous plane
    MatrixPulse pulse = {
        .next_plane = next_plane,
        .on_us = LSB_ON_US * (BIT(next_plane) - BIT(first_plane)),
    };

    return pulse;
}

void Matrix_EnableOutput(void)
{
    // OE is active low, so clear the pin to light the LEDs.
    OE_GPIO_Port->BSRR = (uint32_t)OE_Pin << 16;
}
