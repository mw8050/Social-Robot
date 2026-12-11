/*
 * calibration_usb.c
 *
 * Run a USB CDC serial port on the same USB-C connector used for DFU.
 */

#include "calibration_usb.h"
#include "ear_calibration.h"
#include "motor_driver.h"
#include "usbd_core.h"
#include "usbd_cdc.h"
#include "usbd_desc.h"
#include <string.h>

static USBD_HandleTypeDef usb_device;
static bool usb_started;
static uint8_t receive_buffer[CDC_DATA_FS_OUT_PACKET_SIZE];
static uint8_t transmit_buffer[160];
static bool receive_needs_rearm;
static size_t receive_size;
static size_t receive_used;
static bool motor_menu;

// USB CDC requires a line-coding response even though there is no physical UART
// The seven bytes contain baud rate, stop bits, parity, and data bits
static uint8_t line_coding[7] = {0x00, 0xC2, 0x01, 0x00, 0, 0, 8};

static int8_t calibration_cdc_init(void) {
    receive_needs_rearm = false;
    receive_size = 0U;
    receive_used = 0U;
    return USBD_CDC_SetRxBuffer(&usb_device, receive_buffer);
}

static int8_t calibration_cdc_deinit(void) {
    receive_needs_rearm = false;
    receive_size = 0U;
    receive_used = 0U;
    return USBD_OK;
}

static int8_t calibration_cdc_control(uint8_t command, uint8_t *data, uint16_t length) {
    if (command == CDC_SET_LINE_CODING && length == sizeof(line_coding)) {
        memcpy(line_coding, data, sizeof(line_coding));
    }

    if (command == CDC_GET_LINE_CODING && length >= sizeof(line_coding)) {
        memcpy(data, line_coding, sizeof(line_coding));
    }

    return USBD_OK;
}

static int8_t calibration_cdc_receive(uint8_t *data, uint32_t *length) {
    (void)data;

    // The endpoint stays unarmed while the task owns this packet.
    receive_used = 0U;
    receive_size = *length;
    receive_needs_rearm = true;
    return USBD_OK;
}

static USBD_CDC_ItfTypeDef calibration_interface = {
    .Init = calibration_cdc_init,
    .DeInit = calibration_cdc_deinit,
    .Control = calibration_cdc_control,
    .Receive = calibration_cdc_receive,
};

void calibration_usb_init(void) {
    // Give USB its own 48 MHz clock
	// TIM3 and TIM8 use their original clocks
    RCC_OscInitTypeDef oscillator = {0};
    oscillator.OscillatorType = RCC_OSCILLATORTYPE_HSI48;
    oscillator.HSI48State = RCC_HSI48_ON;
    oscillator.PLL.PLLState = RCC_PLL_NONE;

    if (HAL_RCC_OscConfig(&oscillator) != HAL_OK) {
        return;
    }

    RCC_PeriphCLKInitTypeDef usb_clock = {0};
    usb_clock.PeriphClockSelection = RCC_PERIPHCLK_USB;
    usb_clock.UsbClockSelection = RCC_USBCLKSOURCE_HSI48;
    if (HAL_RCCEx_PeriphCLKConfig(&usb_clock) != HAL_OK) {
        return;
    }

    // Use the host's start-of-frame signal to keep HSI48 synchronized
    __HAL_RCC_CRS_CLK_ENABLE();
    RCC_CRSInitTypeDef sync = {
        .Prescaler = RCC_CRS_SYNC_DIV1,
        .Source = RCC_CRS_SYNC_SOURCE_USB,
        .Polarity = RCC_CRS_SYNC_POLARITY_RISING,
        .ReloadValue = __HAL_RCC_CRS_RELOADVALUE_CALCULATE(48000000, 1000),
        .ErrorLimitValue = 34,
        .HSI48CalibrationValue = 32,
    };
    HAL_RCCEx_CRSConfig(&sync);

    if (USBD_Init(&usb_device, &CDC_Desc, 0U) == USBD_OK &&
        USBD_RegisterClass(&usb_device, &USBD_CDC) == USBD_OK &&
        USBD_CDC_RegisterInterface(&usb_device, &calibration_interface) == USBD_OK) {
        usb_started = USBD_Start(&usb_device) == USBD_OK;
    }
}

// Route a byte only after its destination queue has room.
static bool route_byte(uint8_t byte) {
    if (!motor_menu && byte == 'm') {
        // Finish any earlier ear keys before deciding whether we can switch menus.
        if (ear_calibration_queue_space() != EAR_CALIBRATION_QUEUE_SIZE) {
            return false;
        }
        if (!ear_calibration_is_active()) {
            if (motor_terminal_space() == 0U) {
                return false;
            }
            motor_terminal_receive(MOTOR_MENU_ENTER);
            motor_menu = true;
            return true;
        }
    }

    if (motor_menu) {
        if (motor_terminal_space() == 0U) {
            return false;
        }
        // Reserve the internal enter marker for the router.
        if (byte != MOTOR_MENU_ENTER) {
            motor_terminal_receive(byte);
        }
        if (byte == MOTOR_MENU_EXIT) {
            motor_menu = false;
        }
    } else {
        if (ear_calibration_queue_space() == 0U) {
            return false;
        }
        ear_calibration_receive(byte);
    }
    return true;
}

void calibration_usb_poll(void) {
    if (!usb_started) {
        return;
    }

    // USB can reconfigure the CDC class in its ISR. Mask only USB while using
    // its state so TIM3 can continue refreshing the display
    HAL_NVIC_DisableIRQ(USB_DRD_FS_IRQn);

    if (receive_needs_rearm && usb_device.dev_state == USBD_STATE_CONFIGURED) {
        while (receive_used < receive_size && route_byte(receive_buffer[receive_used])) {
            receive_used++;
        }
        if (receive_used == receive_size) {
            receive_needs_rearm = USBD_CDC_ReceivePacket(&usb_device) != USBD_OK;
        }
    }

    HAL_NVIC_EnableIRQ(USB_DRD_FS_IRQn);
}

bool calibration_usb_write(const char *message) {
    size_t length = strlen(message);
    if (!usb_started || length > sizeof(transmit_buffer)) {
        return false;
    }

    bool started = false;
    HAL_NVIC_DisableIRQ(USB_DRD_FS_IRQn);

    // Keep this buffer intact until USB has finished sending it
    USBD_CDC_HandleTypeDef *cdc = usb_device.pClassData;
    if (usb_device.dev_state == USBD_STATE_CONFIGURED && cdc != NULL && cdc->TxState == 0U) {
        memcpy(transmit_buffer, message, length);
        USBD_CDC_SetTxBuffer(&usb_device, transmit_buffer, (uint16_t) length);
        started = USBD_CDC_TransmitPacket(&usb_device) == USBD_OK;
    }

    HAL_NVIC_EnableIRQ(USB_DRD_FS_IRQn);
    return started;
}
