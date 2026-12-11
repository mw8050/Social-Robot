#include "display.h"
#include "main.h"
#include "matrix.h"

#include "cmsis_os2.h"
#include <stdatomic.h>
#include <stdbool.h>
#include <string.h>

#pragma GCC optimize ("O2")

static uint8_t framebuffer[DISPLAY_HEIGHT][DISPLAY_WIDTH][3];
static MatrixRow scan_frames[2][MATRIX_ROW_PAIRS];
static unsigned active_frame;

// The refresh code tracks the next row pair and PWM plane to load
static unsigned scan_row;
static unsigned scan_plane;

// The face task sets this after packing. Refresh clears it after swapping
static atomic_bool frame_pending;
static bool initialized;

int Display_Init(void)
{
    initialized = Matrix_Init();
    if (!initialized) {
        return -1;
    }

    Display_Clear();
    memset(scan_frames, 0, sizeof scan_frames);
    active_frame = 0;
    scan_row = 0;
    scan_plane = 0;
    frame_pending = false;
    return 0;
}

void Display_Clear(void)
{
    memset(framebuffer, 0, sizeof framebuffer);
}

void Display_SetPixel(uint8_t x, uint8_t y, uint8_t r, uint8_t g, uint8_t b) {
	// Make sure we are updating pixel within the bounds of the display
    if (x >= DISPLAY_WIDTH || y >= DISPLAY_HEIGHT) {
        return;
    }

    framebuffer[y][x][0] = r;
    framebuffer[y][x][1] = g;
    framebuffer[y][x][2] = b;
}


static unsigned rgb_plane(const uint8_t rgb[3], unsigned bit) {
	// Extract desired bit from RGB value and pack it
    return ((rgb[0] >> bit) & 1u) | (((rgb[1] >> bit) & 1u) << 1) | (((rgb[2] >> bit) & 1u) << 2);
}

void Display_Update(void) {

	// If display is not initialized, do not update it
    if (!initialized) {
        return;
    }

    // Wait for refresh to take the previous frame before reusing its buffer
    // The face task sleeps for one RTOS tick while TIM3 keeps scanning
    while (atomic_load_explicit(&frame_pending, memory_order_acquire)) {
        osDelay(1u);
    }

    MatrixRow *pending = scan_frames[active_frame ^ 1u];

    for (unsigned row = 0; row < MATRIX_ROW_PAIRS; ++row) {

        pending[row].plane_change_mask = 0;
        for (unsigned plane = 0; plane < MATRIX_COLOR_BITS; ++plane) {
            // The physical display uses the top four bits of each channel
            unsigned bit = 8u - MATRIX_COLOR_BITS + plane;
            for (unsigned x = 0; x < DISPLAY_WIDTH; ++x) {
                unsigned upper = rgb_plane(framebuffer[row][x], bit);
                unsigned lower = rgb_plane(framebuffer[row + MATRIX_ROW_PAIRS][x], bit);
                pending[row].plane[plane][x] = (uint8_t)(upper | (lower << 3));
            }
            if (plane != 0 && memcmp(pending[row].plane[plane - 1],
                                     pending[row].plane[plane], DISPLAY_WIDTH) != 0) {
                pending[row].plane_change_mask |= (uint8_t)(1u << plane);
            }
        }
    }
    // Publish the frame only after every row pair has been packed
    atomic_store_explicit(&frame_pending, true, memory_order_release);
}

void Display_RefreshPulse(void)
{
    // End the previous pulse before changing the row address or data
    Matrix_Blank();

    // Switch buffers only before the first pulse of a full scan
    if (scan_row == 0 && scan_plane == 0 &&
        atomic_load_explicit(&frame_pending, memory_order_acquire)) {
        active_frame ^= 1u;

        // The old front buffer is now available to the face task
        atomic_store_explicit(&frame_pending, false, memory_order_release);
    }

    // Shift and latch the next group of planes while the panel is blank
    MatrixPulse pulse = Matrix_PreparePulse(
        scan_row,
        &scan_frames[active_frame][scan_row],
        scan_plane
    );

    // Save the position for the next interrupt
    scan_plane = pulse.next_plane;
    if (scan_plane == MATRIX_COLOR_BITS) {
        scan_plane = 0;
        scan_row = (scan_row + 1u) % MATRIX_ROW_PAIRS;
    }

    // TIM3 is stopped. Load the duration in 1 us ticks and start from zero
    TIM3->ARR = pulse.on_us - 1u;
    TIM3->CNT = 0u;

    // Light the latched pixels and start the timer that will end this pulse
    Matrix_EnableOutput();
    TIM3->CR1 |= TIM_CR1_CEN;
}

void Display_StartRefresh(void)
{
    // One-pulse mode stops TIM3 automatically at the next update event
    TIM3->CR1 |= TIM_CR1_OPM;
    TIM3->SR = ~TIM_SR_UIF;
    TIM3->DIER |= TIM_DIER_UIE;

    // Load the first pulse. TIM3 interrupts handle the rest
    Display_RefreshPulse();
}

void Display_Shutdown(void)
{
    if (initialized) {
        // Stop scheduling pulses before blanking the panel
        TIM3->DIER &= ~TIM_DIER_UIE;
        TIM3->CR1 &= ~TIM_CR1_CEN;
        TIM3->SR = ~TIM_SR_UIF;
        Matrix_Blank();
        initialized = false;
    }
}
