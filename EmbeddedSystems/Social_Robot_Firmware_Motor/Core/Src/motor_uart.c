#include "motor_uart.h"
#include "main.h"

#define MOTOR_TX_TIMEOUT_MS 25U
#define MOTOR_REPLY_TIMEOUT_MS 40U

typedef struct {
    USART_TypeDef *instance;
    GPIO_TypeDef *gpio;
    uint16_t pin;
    uint8_t alternate;
} MotorPort;

// Board 2 schematic sheets 3 and 4, plus the STM32H562 alternate-function tables.
static const MotorPort ports[MOTOR_PORT_COUNT] = {
    {USART1, GPIOB, GPIO_PIN_6, GPIO_AF7_USART1}, // UART0, J2
    {UART7,  GPIOB, GPIO_PIN_4, GPIO_AF11_UART7}, // UART1, J3
    {UART5,  GPIOC, GPIO_PIN_12, GPIO_AF8_UART5}, // UART2, J4
    {UART4,  GPIOC, GPIO_PIN_10, GPIO_AF8_UART4}, // UART3, J5
};

static UART_HandleTypeDef uart_handles[MOTOR_PORT_COUNT];
static uint32_t port_baud[MOTOR_PORT_COUNT];
static MotorStream reply_stream;

uint32_t motor_uart_get_baud(uint8_t port) {
    if (port >= MOTOR_PORT_COUNT) {
        return 0U;
    }
    return port_baud[port] == 0U ? MOTOR_DEFAULT_BAUD : port_baud[port];
}

bool motor_uart_set_baud(uint8_t port, uint32_t baud) {
    if (port >= MOTOR_PORT_COUNT ||
        (baud != 9600U && baud != 57600U && baud != 115200U && baud != 1000000U)) {
        return false;
    }

    port_baud[port] = baud;
    return true;
}

static bool motor_uart_open(uint8_t port) {
    const MotorPort *pins = &ports[port];
    UART_HandleTypeDef *uart = &uart_handles[port];
    uint32_t baud = motor_uart_get_baud(port);

    if (uart->Instance != NULL && uart->Init.BaudRate == baud) {
        return true;
    }

    switch (port) {
        case 0: __HAL_RCC_USART1_CLK_ENABLE(); break;
        case 1: __HAL_RCC_UART7_CLK_ENABLE(); break;
        case 2: __HAL_RCC_UART5_CLK_ENABLE(); break;
        case 3: __HAL_RCC_UART4_CLK_ENABLE(); break;
        default: return false;
    }

    uart->Instance = pins->instance;
    uart->Init = (UART_InitTypeDef) {
        .BaudRate = baud,
        .WordLength = UART_WORDLENGTH_8B,
        .StopBits = UART_STOPBITS_1,
        .Parity = UART_PARITY_NONE,
        .Mode = UART_MODE_RX,
        .HwFlowCtl = UART_HWCONTROL_NONE,
        .OverSampling = UART_OVERSAMPLING_16,
        .OneBitSampling = UART_ONE_BIT_SAMPLE_DISABLE,
        .ClockPrescaler = UART_PRESCALER_DIV1,
    };

    if (HAL_HalfDuplex_Init(uart) != HAL_OK || HAL_UARTEx_EnableFifoMode(uart) != HAL_OK ||
        HAL_HalfDuplex_EnableReceiver(uart) != HAL_OK) {
        uart->Instance = NULL;
        return false;
    }

    __HAL_RCC_GPIOB_CLK_ENABLE();
    __HAL_RCC_GPIOC_CLK_ENABLE();
    // Leave the pin released between requests, while retaining the UART input
    // path on this pin. Switch to push-pull only for active transmission.
    GPIO_InitTypeDef gpio = {
        .Pin = pins->pin,
        .Mode = GPIO_MODE_AF_OD,
        .Pull = GPIO_NOPULL,
        .Speed = GPIO_SPEED_FREQ_HIGH,
        .Alternate = pins->alternate,
    };
    HAL_GPIO_Init(pins->gpio, &gpio);
    return true;
}

bool motor_uart_exchange(uint8_t port, uint8_t id, const uint8_t *request,
                         size_t request_size, size_t expected_size, MotorReply *reply) {
    if (port >= MOTOR_PORT_COUNT || request == NULL || reply == NULL ||
        request_size == 0U || request_size > MOTOR_PACKET_MAX || !motor_uart_open(port)) {
        return false;
    }

    UART_HandleTypeDef *uart = &uart_handles[port];
    const MotorPort *pins = &ports[port];
    motor_stream_reset(&reply_stream);
    __HAL_UART_SEND_REQ(uart, UART_RXDATA_FLUSH_REQUEST);
    __HAL_UART_CLEAR_FLAG(uart, UART_CLEAR_OREF | UART_CLEAR_NEF | UART_CLEAR_FEF);

    if (HAL_HalfDuplex_EnableTransmitter(uart) != HAL_OK) {
        return false;
    }

    // Drive both levels during TX for the TXB0104. Release the pin in open
    // drain as soon as TC confirms the final stop bit has left the UART.
    CLEAR_BIT(pins->gpio->OTYPER, pins->pin);
    HAL_StatusTypeDef sent = HAL_UART_Transmit(uart, request, (uint16_t)request_size, MOTOR_TX_TIMEOUT_MS);
    SET_BIT(pins->gpio->OTYPER, pins->pin);
    if (HAL_HalfDuplex_EnableReceiver(uart) != HAL_OK || sent != HAL_OK) {
        return false;
    }

    // Use one deadline for the whole reply. The FIFO absorbs short preemptions.
    uint32_t started = HAL_GetTick();
    while (HAL_GetTick() - started < MOTOR_REPLY_TIMEOUT_MS) {
        uint32_t flags = uart->Instance->ISR;
        if (flags & (USART_ISR_ORE | USART_ISR_NE | USART_ISR_FE)) {
            return false;
        }
        if (flags & USART_ISR_RXNE_RXFNE) {
            uint8_t byte = (uint8_t)uart->Instance->RDR;
            if (motor_stream_feed(&reply_stream, byte, id, reply) &&
                (reply->error != 0U || reply->size == expected_size)) {
                return true;
            }
        }
    }

    return false;
}
