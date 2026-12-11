#ifndef DISPLAY_H
#define DISPLAY_H

#include <stdint.h>

#define DISPLAY_WIDTH  64
#define DISPLAY_HEIGHT 64

int Display_Init(void);
void Display_Clear(void);
void Display_SetPixel(uint8_t x, uint8_t y, uint8_t r, uint8_t g, uint8_t b);

// Pack and publish the next frame from the face task
void Display_Update(void);
void Display_Shutdown(void);

// Start the scan after Display_Init and TIM3 initialization
void Display_StartRefresh(void);

// End the current pulse and start the next one from the TIM3 interrupt
void Display_RefreshPulse(void);

#endif
