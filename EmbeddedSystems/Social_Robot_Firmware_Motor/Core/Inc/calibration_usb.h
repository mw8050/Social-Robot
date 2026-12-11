#ifndef INC_CALIBRATION_USB_H_
#define INC_CALIBRATION_USB_H_

#include <stdbool.h>

// Start the USB virtual serial port after the scheduler starts
void calibration_usb_init(void);

// Route received bytes and rearm the USB endpoint.
void calibration_usb_poll(void);

// Return true once USB accepts the message into its transmit buffer
bool calibration_usb_write(const char *message);

#endif
