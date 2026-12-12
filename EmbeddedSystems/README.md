# Social Robot Firmware

STM32CubeIDE firmware for Board 2 of the social robot. It updates the HUB75 face display, drives the two ear servos, and communicates with DYNAMIXEL motors over half-duplex UART using Protocol 2.0. The board’s USB-C port provides a serial terminal for calibration, diagnostics, and movement.

## Build and connect

1. Import this folder as an existing project in STM32CubeIDE and build **Debug**.
2. Program `Debug/Social_Robot_Firmware_Motor.hex` using the board’s USB DFU workflow, then boot the application normally.
3. Open the board’s USB serial COM port at **115200, 8N1**. The DYNAMIXEL buses have separate baud settings.
4. Press `?` for ear calibration help or `m` to open the DYNAMIXEL motor menu. Type `help` and press Enter to list motor commands. Press **Ctrl+]** to return to the ear menu.

Submit motor commands with Enter. During ear or motor calibration, send `+`, `-`, `?`, and `q` as individual keypresses. Enter confirms the current calibration point.

## Ear servos

The home and forward pulse widths currently in [ears.c](https://github.com/mw8050/Social-Robot/blob/main/EmbeddedSystems/Social_Robot_Firmware_Motor/Core/Src/ears.c) were calibrated on the assembled robot. The firmware uses these values at startup and when the Interested expression moves the ears. Recalibrate if you replace or reposition a servo, horn, or linkage.

| J11 signal pin | Schematic net | STM32 pin | PWM channel |
| --- | --- | --- | --- |
| 1 | Servo1 | PC6 | TIM8 CH1 |
| 2 | Servo0 | PC7 | TIM8 CH2 |

| Key | Action |
| --- | --- |
| `?` | Show the controls or repeat the active calibration prompt. |
| `c` | Start ear calibration. The order is pin 1 home, pin 1 forward, pin 2 home, pin 2 forward. |
| `+` / `-` | Increase or decrease the pulse width for the selected pose. The terminal reports the pulse width in microseconds. |
| **Enter** | Accept the pose and advance. The fourth confirmation applies all four values. |
| `q` | Cancel and restore the previously applied values. |
| `m` | Open the motor menu when ear calibration is idle. |

### Change the calibrated startup values

1. Press `c` and use `+`, `-`, and Enter to calibrate all four poses.
2. Record the four pulse widths printed at the end. Terminal changes take effect immediately and are stored in RAM.
3. Open [ears.c](https://github.com/mw8050/Social-Robot/blob/main/EmbeddedSystems/Social_Robot_Firmware_Motor/Core/Src/ears.c) and update `home_us` and `forward_us` in the `ear_positions` initializer. Use `EAR_SERVO1` for J11 pin 1 and `EAR_SERVO0` for J11 pin 2.
4. Rebuild and flash. The updated initializer becomes the calibration loaded at startup.

## DYNAMIXEL motor menu

### Ports and arguments

| `PORT` | Board connector | STM32 pin | Peripheral |
| --- | --- | --- | --- |
| `0` | J2 | PB6 | USART1 |
| `1` | J3 | PB4 | UART7 |
| `2` | J4 | PC12 | UART5 |
| `3` | J5 | PC10 | UART4 |

The firmware drives PB13 high at startup to enable the motor supply regulator. The default DYNAMIXEL bus rate is **57,600 baud**.

| Argument | Meaning |
| --- | --- |
| `ID` | Individual DYNAMIXEL ID, `0`–`252`. Use the actuator’s assigned ID on that bus. |
| `SLOT` | Firmware configuration slot, `0`–`7`. Each slot associates a port and ID with measured travel limits and profile settings. A port and ID pair can appear in only one slot. |
| `LOW HOME HIGH` | Single-turn encoder counts, `0`–`4095`, with `LOW < HIGH` and `LOW ≤ HOME ≤ HIGH`. Use the assembled joint’s measured travel limits. |
| `VELOCITY ACCELERATION` | Raw DYNAMIXEL velocity-based profile values. The slot accepts velocity `1`–`1023` and acceleration `1`–`32767`. The movement code caps each at `10`. |

### Communication and diagnostics

| Command | Action |
| --- | --- |
| `help` | List commands and arguments. |
| `status` | Show whether calibration is configured and list the current baud rate for each bus. |
| `baud PORT RATE` | Change the STM32 bus rate in RAM. Supported rates are `9600`, `57600`, `115200`, and `1000000`. The motor keeps its own baud setting. |
| `ping PORT ID` | Report the actuator’s model number and firmware version. |
| `position PORT ID` | Read the measured encoder position from register 132. |
| `inspect SLOT` | Read a configured motor’s mode, torque state, hardware status, profile settings, and position. This is a diagnostic snapshot. |
| `fault PORT ID` | Read Hardware Error Status from register 70, including when the reply carries the `0x80` hardware alert. For example, register 70 value `0x20` indicates overload. |
| `reboot PORT ID` | Restart the addressed actuator and report whether it acknowledged the request. The STM32 keeps running and retains its RAM calibration. |

For motor ID 1 on J2, start with `ping 0 1` and `position 0 1`. If the motor reports an overload, resolve the cause before using `reboot 0 1`. Wait for startup, then run `fault 0 1` again. An actuator configured for startup torque may energize as it restarts.

### Slot settings and motor calibration

| Command | Action |
| --- | --- |
| `set SLOT PORT ID LOW HOME HIGH VELOCITY ACCELERATION` | Create or replace a slot’s settings in RAM. The motor stays where it is. |
| `show SLOT` | Display the slot’s port, ID, positions, and profile values. |
| `clear SLOT` | Clear one slot in RAM. |
| `cal SLOT` | Start interactive calibration using the slot’s current limits as the test range. Configure the slot with `set` first. |
| `backup` | Print the current slot configuration as `clear` and `set` commands. Copy the lines between the markers. After a restart, replay them one line at a time and use `show SLOT` to verify the restored values. |

To calibrate slot 0, enter `cal 0`. Use `+` or `-` to jog up to four encoder counts at a time. Wait for the motor to settle before pressing Enter to capture its measured position. The order is **LOW → HOME → HIGH**.

Press `?` to read the position and repeat the prompt. Press `q` to cancel and keep the previous slot settings. The motor stays at its last commanded target. The third successful capture applies all three positions in RAM. Use `backup` to keep a copy across STM32 restarts.

### Movement

| Command | Action |
| --- | --- |
| `move SLOT STEP` | Move relative to the measured position. `STEP` is a nonzero signed integer from `-16` to `+16` counts. Example `move 0 +4`. |
| `move max SLOT ID` | Toggle between absolute count `0` and the slot’s `HIGH`. At `HIGH` or a nonzero position within four counts below it, the next target is `0`. Otherwise the target is `HIGH`. The ID must match the slot, and both endpoints must fall within the slot and motor limits. |
| `move absolute PORT ID COUNT` | Move to an absolute encoder count from `0` to `4095`. The port and ID must match a configured slot. The target must fall within both the slot and motor limits. |
| `preview FIRST SHOULDER_A SHOULDER_B ROTATION ELBOW OTHER_ELBOW CYCLES` | Print a wave’s targets without moving the motors. `FIRST` is `0` or `4` and selects four consecutive arm slots. The five position arguments are raw encoder counts. `CYCLES` is `1`–`5`. |

Movement supports the XC430-T240BB and 2XC430-W250. The firmware checks for Position Control Mode, velocity-based profiles, torque-on-goal disabled, Status Return Level 2, a stopped motor, and no hardware error. It can enable torque and leave it on to hold position. A successful write confirms that the target was accepted. Use `position PORT ID` to check where the motor actually arrived.

**Encoder zero is an absolute position.** Use `move max` only when the assembled joint has verified clearance through the full range from zero to `HIGH`. For a neck joint with a nonzero safe minimum, use `move absolute` with a verified endpoint.

## Source map

| File | Responsibility |
| --- | --- |
| [main.c](https://github.com/mw8050/Social-Robot/blob/main/EmbeddedSystems/Social_Robot_Firmware_Motor/Core/Src/main.c) | Startup, GPIO, timer setup, and motor regulator enable. |
| [face_app.c](https://github.com/mw8050/Social-Robot/blob/main/EmbeddedSystems/Social_Robot_Firmware_Motor/Core/Src/face_app.c) | Face expressions and timing, including the Interested expression. |
| [ears.c](https://github.com/mw8050/Social-Robot/blob/main/EmbeddedSystems/Social_Robot_Firmware_Motor/Core/Src/ears.c) and [ear_calibration.c](Core/Src/ear_calibration.c) | Ear PWM settings and interactive calibration. |
| [calibration_usb.c](https://github.com/mw8050/Social-Robot/blob/main/EmbeddedSystems/Social_Robot_Firmware_Motor/Core/Src/calibration_usb.c) | USB serial interface and routing between menus. |
| [motor_task.c](https://github.com/mw8050/Social-Robot/blob/main/EmbeddedSystems/Social_Robot_Firmware_Motor/Core/Src/motor_task.c) | Motor terminal commands, slot calibration, diagnostics, and movement checks. |
| [motor_uart.c](https://github.com/mw8050/Social-Robot/blob/main/EmbeddedSystems/Social_Robot_Firmware_Motor/Core/Src/motor_uart.c) and [motor_driver.c](https://github.com/mw8050/Social-Robot/blob/main/EmbeddedSystems/Social_Robot_Firmware_Motor/Core/Src/motor_driver.c) | Board UART transport and DYNAMIXEL packet handling. |

See the [ROBOTIS DYNAMIXEL Protocol 2.0 reference](https://emanual.robotis.com/docs/en/dxl/protocol2/) for packet and instruction details.