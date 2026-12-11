/*
 * idle_animation.c
 *
 * Source code for idle animation module
 *
 *  Created on: Dec 1, 2026
 *      Author: Manuel Waisbord <waisbordmanuel@gmail.com>
 */

#include "idle_animation.h"
#include "display.h"

#include <stdint.h>

// Text properties
#define LETTER_WIDTH 5
#define LETTER_HEIGHT 7
#define LETTER_GAP 1
#define TEXT_SCALE 3

// Text color
#define TEXT_RED 247
#define TEXT_GREEN 105
#define TEXT_BLUE 2

// Each number represents one row of a letter. 1 means draw that pixel. MSB is left-most bit
static const uint8_t rit_letters[][LETTER_HEIGHT] = {
	    // R
	    {0b11110, 0b10001, 0b10001, 0b11110, 0b10100, 0b10010, 0b10001},

	    // I
	    {0b11111, 0b00100, 0b00100, 0b00100, 0b00100, 0b00100, 0b11111},

	    // T
	    {0b11111, 0b00100, 0b00100, 0b00100, 0b00100, 0b00100, 0b00100}
};

// Draw one letter based on its top-left corner
static void draw_letter(const uint8_t letter[LETTER_HEIGHT], int left, int top) {

	for (int y = 0; y < LETTER_HEIGHT * TEXT_SCALE; y++) {

		// Resuse each bitmap row for TEXT_SCALE display rows
		uint8_t row_bits = letter[y / TEXT_SCALE];

		for (int x = 0; x < LETTER_WIDTH * TEXT_SCALE; x++) {

			// Reuse each bitmap column for TEXT_SCALE display cols
			int bitmap_col = x / TEXT_SCALE;
			int pixel_mask = 1 << (LETTER_WIDTH - 1 - bitmap_col);

			// Leave empty parts transparent and draw the rest
			if ((row_bits & pixel_mask) != 0) {
				Display_SetPixel((uint8_t)(left + x), (uint8_t) (top + y), TEXT_RED, TEXT_GREEN, TEXT_BLUE);
			}

		}

	}

}

void idle_animation_draw(void)
{
    const unsigned letter_count = sizeof rit_letters / sizeof rit_letters[0];

    // Count the gaps between letters, then scale to display pixels
    const unsigned text_width = (letter_count * LETTER_WIDTH + (letter_count - 1U) * LETTER_GAP) * TEXT_SCALE;
    const unsigned text_height = LETTER_HEIGHT * TEXT_SCALE;

    // Center the complete word on the display.
    const unsigned left = (DISPLAY_WIDTH - text_width) / 2;
    const unsigned top = (DISPLAY_HEIGHT - text_height) / 2;

    for (int i = 0; i < letter_count; ++i) {
        unsigned letter_left = left + i * (LETTER_WIDTH + LETTER_GAP) * TEXT_SCALE;
        draw_letter(rit_letters[i], letter_left, top);
    }
}



