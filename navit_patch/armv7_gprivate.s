.cpu cortex-a7
.eabi_attribute Tag_CPU_arch, 10
.syntax unified
.thumb
.text
.global _start
.thumb_func
_start:
g_private_get:            @ 0xbbea0, max 0x20 bytes
  push {r4, lr}
  mov r4, r0
  bl ensure
  ldr r0, [r4]
  pop.w {r4, lr}
  b.w GETSPEC
  .align 5, 0xbf00         @ pad to 0xbbec0 (nop)
.thumb_func
ensure:                   @ 0xbbec0, max 0x24 bytes
  push {r4, lr}
  mov r4, r0
  ldr r0, [r4, #4]
  cbnz r0, 1f
  mov r0, r4
  movs r1, #0
  blx KEYCREATE
  movs r0, #1
  str r0, [r4, #4]
1:
  pop {r4, pc}
