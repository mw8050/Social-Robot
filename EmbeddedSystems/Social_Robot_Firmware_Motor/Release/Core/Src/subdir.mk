################################################################################
# Automatically-generated file. Do not edit!
# Toolchain: GNU Tools for STM32 (14.3.rel1)
################################################################################

# Add inputs and outputs from these tool invocations to the build variables 
C_SRCS += \
../Core/Src/animation.c \
../Core/Src/app_freertos.c \
../Core/Src/calibration_usb.c \
../Core/Src/display.c \
../Core/Src/ear_calibration.c \
../Core/Src/ears.c \
../Core/Src/face.c \
../Core/Src/face_animations.c \
../Core/Src/face_app.c \
../Core/Src/face_task.c \
../Core/Src/idle_animation.c \
../Core/Src/main.c \
../Core/Src/matrix.c \
../Core/Src/motor_driver.c \
../Core/Src/motor_task.c \
../Core/Src/motor_uart.c \
../Core/Src/servo.c \
../Core/Src/stm32h5xx_hal_msp.c \
../Core/Src/stm32h5xx_hal_timebase_tim.c \
../Core/Src/stm32h5xx_it.c \
../Core/Src/syscalls.c \
../Core/Src/sysmem.c \
../Core/Src/system_stm32h5xx.c \
../Core/Src/usbd_conf.c \
../Core/Src/usbd_desc.c 

OBJS += \
./Core/Src/animation.o \
./Core/Src/app_freertos.o \
./Core/Src/calibration_usb.o \
./Core/Src/display.o \
./Core/Src/ear_calibration.o \
./Core/Src/ears.o \
./Core/Src/face.o \
./Core/Src/face_animations.o \
./Core/Src/face_app.o \
./Core/Src/face_task.o \
./Core/Src/idle_animation.o \
./Core/Src/main.o \
./Core/Src/matrix.o \
./Core/Src/motor_driver.o \
./Core/Src/motor_task.o \
./Core/Src/motor_uart.o \
./Core/Src/servo.o \
./Core/Src/stm32h5xx_hal_msp.o \
./Core/Src/stm32h5xx_hal_timebase_tim.o \
./Core/Src/stm32h5xx_it.o \
./Core/Src/syscalls.o \
./Core/Src/sysmem.o \
./Core/Src/system_stm32h5xx.o \
./Core/Src/usbd_conf.o \
./Core/Src/usbd_desc.o 

C_DEPS += \
./Core/Src/animation.d \
./Core/Src/app_freertos.d \
./Core/Src/calibration_usb.d \
./Core/Src/display.d \
./Core/Src/ear_calibration.d \
./Core/Src/ears.d \
./Core/Src/face.d \
./Core/Src/face_animations.d \
./Core/Src/face_app.d \
./Core/Src/face_task.d \
./Core/Src/idle_animation.d \
./Core/Src/main.d \
./Core/Src/matrix.d \
./Core/Src/motor_driver.d \
./Core/Src/motor_task.d \
./Core/Src/motor_uart.d \
./Core/Src/servo.d \
./Core/Src/stm32h5xx_hal_msp.d \
./Core/Src/stm32h5xx_hal_timebase_tim.d \
./Core/Src/stm32h5xx_it.d \
./Core/Src/syscalls.d \
./Core/Src/sysmem.d \
./Core/Src/system_stm32h5xx.d \
./Core/Src/usbd_conf.d \
./Core/Src/usbd_desc.d 


# Each subdirectory must supply rules for building sources it contributes
Core/Src/%.o Core/Src/%.su Core/Src/%.cyclo: ../Core/Src/%.c Core/Src/subdir.mk
	arm-none-eabi-gcc "$<" -mcpu=cortex-m33 -std=gnu11 -DUSE_HAL_DRIVER -DSTM32H562xx -DHAL_PCD_MODULE_ENABLED -DHAL_UART_MODULE_ENABLED -c -I../Core/Inc -I../Drivers/STM32H5xx_HAL_Driver/Inc -I../Drivers/STM32H5xx_HAL_Driver/Inc/Legacy -I../Drivers/CMSIS/Device/ST/STM32H5xx/Include -I../Drivers/CMSIS/Include -I../Middlewares/Third_Party/FreeRTOS/Source/include/ -I../Middlewares/Third_Party/FreeRTOS/Source/portable/GCC/ARM_CM33_NTZ/non_secure/ -I../Middlewares/Third_Party/FreeRTOS/Source/CMSIS_RTOS_V2/ -I../Middlewares/Third_Party/CMSIS/RTOS2/Include/ -I../Middlewares/ST/STM32_USB_Device_Library/Core/Inc -I../Middlewares/ST/STM32_USB_Device_Library/Class/CDC/Inc -Os -ffunction-sections -fdata-sections -Wall -fstack-usage -fcyclomatic-complexity -ftls-model=local-exec -MMD -MP -MF"$(@:%.o=%.d)" -MT"$@" --specs=nano.specs -mfpu=fpv5-sp-d16 -mfloat-abi=hard -mthumb -o "$@"

clean: clean-Core-2f-Src

clean-Core-2f-Src:
	-$(RM) ./Core/Src/animation.cyclo ./Core/Src/animation.d ./Core/Src/animation.o ./Core/Src/animation.su ./Core/Src/app_freertos.cyclo ./Core/Src/app_freertos.d ./Core/Src/app_freertos.o ./Core/Src/app_freertos.su ./Core/Src/calibration_usb.cyclo ./Core/Src/calibration_usb.d ./Core/Src/calibration_usb.o ./Core/Src/calibration_usb.su ./Core/Src/display.cyclo ./Core/Src/display.d ./Core/Src/display.o ./Core/Src/display.su ./Core/Src/ear_calibration.cyclo ./Core/Src/ear_calibration.d ./Core/Src/ear_calibration.o ./Core/Src/ear_calibration.su ./Core/Src/ears.cyclo ./Core/Src/ears.d ./Core/Src/ears.o ./Core/Src/ears.su ./Core/Src/face.cyclo ./Core/Src/face.d ./Core/Src/face.o ./Core/Src/face.su ./Core/Src/face_animations.cyclo ./Core/Src/face_animations.d ./Core/Src/face_animations.o ./Core/Src/face_animations.su ./Core/Src/face_app.cyclo ./Core/Src/face_app.d ./Core/Src/face_app.o ./Core/Src/face_app.su ./Core/Src/face_task.cyclo ./Core/Src/face_task.d ./Core/Src/face_task.o ./Core/Src/face_task.su ./Core/Src/idle_animation.cyclo ./Core/Src/idle_animation.d ./Core/Src/idle_animation.o ./Core/Src/idle_animation.su ./Core/Src/main.cyclo ./Core/Src/main.d ./Core/Src/main.o ./Core/Src/main.su ./Core/Src/matrix.cyclo ./Core/Src/matrix.d ./Core/Src/matrix.o ./Core/Src/matrix.su ./Core/Src/motor_driver.cyclo ./Core/Src/motor_driver.d ./Core/Src/motor_driver.o ./Core/Src/motor_driver.su ./Core/Src/motor_task.cyclo ./Core/Src/motor_task.d ./Core/Src/motor_task.o ./Core/Src/motor_task.su ./Core/Src/motor_uart.cyclo ./Core/Src/motor_uart.d ./Core/Src/motor_uart.o ./Core/Src/motor_uart.su ./Core/Src/servo.cyclo ./Core/Src/servo.d ./Core/Src/servo.o ./Core/Src/servo.su ./Core/Src/stm32h5xx_hal_msp.cyclo ./Core/Src/stm32h5xx_hal_msp.d ./Core/Src/stm32h5xx_hal_msp.o ./Core/Src/stm32h5xx_hal_msp.su ./Core/Src/stm32h5xx_hal_timebase_tim.cyclo ./Core/Src/stm32h5xx_hal_timebase_tim.d ./Core/Src/stm32h5xx_hal_timebase_tim.o ./Core/Src/stm32h5xx_hal_timebase_tim.su ./Core/Src/stm32h5xx_it.cyclo ./Core/Src/stm32h5xx_it.d ./Core/Src/stm32h5xx_it.o ./Core/Src/stm32h5xx_it.su ./Core/Src/syscalls.cyclo ./Core/Src/syscalls.d ./Core/Src/syscalls.o ./Core/Src/syscalls.su ./Core/Src/sysmem.cyclo ./Core/Src/sysmem.d ./Core/Src/sysmem.o ./Core/Src/sysmem.su ./Core/Src/system_stm32h5xx.cyclo ./Core/Src/system_stm32h5xx.d ./Core/Src/system_stm32h5xx.o ./Core/Src/system_stm32h5xx.su ./Core/Src/usbd_conf.cyclo ./Core/Src/usbd_conf.d ./Core/Src/usbd_conf.o ./Core/Src/usbd_conf.su ./Core/Src/usbd_desc.cyclo ./Core/Src/usbd_desc.d ./Core/Src/usbd_desc.o ./Core/Src/usbd_desc.su

.PHONY: clean-Core-2f-Src

