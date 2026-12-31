package com.wifihires.audio.audio

/**
 * Comprehensive built-in audiophile DAC database (Brand, Model, DAC Chip/Architecture, SINAD dB).
 * Chunked to stay well under JVM 64KB UTF-8 constant pool limits.
 */
internal object DacCatalogData {
    val CSV_CHUNKS: List<String> = listOf(
        """
Topping,D90SE,ESS ES9038PRO,123
Gustard,X18,ESS ES9038PRO,123
Okto,dac8 stereo,ESS ES9028PRO,122
Topping,DX5,2x ESS ES9068AS,122
Loxjie,D40,2x ESS ES9068AS,122
SMSL,SU-9n,ESS ES9038PRO,121
Gustard,X16,2x ESS ES9068AS,121
Mola Mola,Tambaqui,Discrete PWM 32-stage (FPGA),121
SMSL,M400,AKM AK4499EQ,121
SMSL,M500 MKII,ESS ES9038PRO,121
Topping,E50,ESS ES9068AS,121
Matrix Audio,X-SABRE Pro,ESS ES9038PRO,121
Loxjie,D50,AKM AK4499EQ,121
Topping,D90,AKM AK4499EQ,120
SMSL,SU-9,ESS ES9038PRO,120
Gustard,X26Pro,2x ESS ES9038PRO,120
Matrix Audio,Element X,ESS ES9038PRO,120
Topping,D70s MQA,2x AKM AK4497EQ,120
Sabaj,A20d,2x ESS ES9038Q2M (2021),120
SMSL,SU-8S,ESS ES9068AS,120
Topping,D30Pro,4x Cirrus Logic CS43198,120
SONCOZ,SGD1,2x ESS ES9038Q2M,120
Topping,DX7 Pro,ESS ES9038PRO,119
Loxjie,D30 (2021),ESS ES9068AS,119
Sabaj,D5,ESS ES9038PRO,119
Topping,D10 Balanced,ESS ES9038Q2M,118
Okto Research,DAC8,ESS ES9028PRO,118
Gustard,A18,AKM AK4499EQ,118
Khadas,Tone2 Bal,ESS ES9038Q2M,118
SMSL,SU-6,ESS ES9038Q2M,118
Topping,EX5,2x ESS ES9038Q2M,118
SMSL,M500 XLR,ESS ES9038PRO,117
SMSL,D300,ROHM BD34301EKV,117
Universal Audio,X16,ESS ES9028PRO,117
Topping,DX3 Pro+,ESS ES9038Q2M,117
Aune,S8,ESS ES9038PRO,116
Auralic,Vega G2,ESS Sabre Custom (Fusion DAC),116
Oppo,UDP-205,2x ESS ES9038PRO,115
RME,ADI-2 DAC V2,AKM AK4493EQ,115
Gustard,X26 XLR,2x ESS ES9038PRO,115
SMSL,D1 Balanced,2x ESS ES9038PRO,114
Minidsp,Flex,ESS ES9017 / AKM,114
Singxer,SDA-2,AKM AK4497EQ,114
Soncoz,LA-QXD1,ESS ES9038Q2M,114
Schiit,Modius,AKM AK4493EQ,114
Loxjie,D30 (2020),AKM AK4493EQ,114
Aune,X1s GT,ESS ES9038Q2M,114
Chord,Qutest,Xilinx Artix-7 FPGA (WTA Pulse Array),114
SMSL,Sanskrit 10th MK II,AKM AK4493EQ,114
Hidizs,S8,Cirrus Logic CS43131,114
Exasound,E32,ESS ES9028PRO,114
Lavaudio,DS600,2x ESS ES9038Q2M,113
Allo,Boss 2,Cirrus Logic CS43198,113
Auralic,Vega,ESS ES9018,113
Matrix Audio,Element i,ESS ES9028PRO,113
Monoprice,Liquid Spark by AC,AKM AK4493EQ,113
MOTU,UltraLite-mk5,ESS ES9026PRO,113
Lotoo,PAW Gold Touch,AKM AK4497EQ,113
Matrix Audio,mini-i Pro 3,ESS ES9038Q2M,113
Topping,D10s,ESS ES9038Q2M,112
Hidizs,S9,AKM AK4493EQ,112
Topping,E30,AKM AK4493EQ,112
Panasonic,DP-UB9000,AKM AK4493EQ / ESS ES9026PRO,112
Minidsp,SHD,AKM AK4490EQ,112
Benchmark,DAC3,ESS ES9028PRO,112
Yulong,DA10,AKM AK4497EQ,112
RME,ADI-2 DAC,AKM AK4490EQ,112
SMSL,DP5,ESS ES9038PRO,112
SMSL,D1 Unbalanced,2x ESS ES9038PRO,112
MOTU,624 4V,ESS ES9016S,112
JDS Labs,Atom DAC+,ESS ES9018K2M,112
JDS Labs,Element III,ESS ES9018K2M,112
March Audio,dac1,ESS ES9038Q2M,111
Topping,D50s,2x ESS ES9038Q2M,111
DACDAC,1 HS,Undisclosed (Digital Amp Co.),111
Aune,X1S,ESS ES9018K2M / ES9038Q2M,111
Yulong,Aquila II,ESS ES9038PRO,111
MOTU,M2,ESS ES9016S,111
E1DA,9038D,ESS ES9038Q2M,111
Loxjie,D10,ESS ES9038Q2M,111
MOTU,M4,ESS ES9016S,111
Schiit,Modi 3+,AKM AK4490EQ,111
FX-Audio,DAC-M1,ESS ES9038Q2M,110
Linn,Akurate DSM,AKM AK4497EQ (Katalyst),110
Grace Design,m900,AKM AK4490EQ,110
Allo,Katana,ESS ES9038Q2M,110
Khadas,Tone Board,ESS ES9038Q2M,110
Aurender,A10,2x AKM AK4490EQ,110
Aurender,A10 Balanced,2x AKM AK4490EQ,110
E1DA,9038S,ESS ES9038Q2M,110
JDS Labs,Atom DAC,AKM AK4490EQ,110
Audiophonics,EVO-SABRE,2x ESS ES9038Q2M,110
Chord,Mojo 2,Xilinx Artix-7 FPGA (WTA Pulse Array),110
Orchard Audio,ApplePi Balanced,2x TI Burr-Brown PCM1794A,110
Aiyima,DAC-A6,ESS ES9038Q2M,110
Geshelli,ENOG2 RCA,AKM AK4493EQ,110
SMSL,SU-8 V2,2x ESS ES9038Q2M,110
Topping,D70,2x AKM AK4497EQ,110
Oppo,HA-1,ESS ES9018,109
Dense,Adapt Ref,ESS Sabre 32-bit,109
LG,G7 ThinQ Quad DAC,ESS ES9218P,109
JDS Labs,EL DAC S/PDIF,AKM AK4490EQ,109
Chord,2Qute,Xilinx Spartan-6 FPGA (WTA Pulse Array),109
Audiophonics,RASPDAC,ESS ES9038Q2M,109
Hidizs,DH80s,ESS ES9281C PRO,109
Geshelli,JNOG,AKM AK4493EQ,109
Topping,D50,2x ESS ES9038Q2M,109
Chord,Hugo 1,Xilinx Spartan-6 FPGA (WTA Pulse Array),109
Hegel,HD12 DSD,AKM AK4399,109
FiiO,M15,2x AKM AK4499EQ,109
NAD,M51,Zetex Direct Digital PWM,108
EarMen,Donald,Cirrus Logic CS43198,108
Topping,DX7s,2x ESS ES9038Q2M,108
Minidsp,SHD Power,TI TAS5548 Direct Digital PWM,108
Orchard Audio,ApplePi Unbalanced,2x TI Burr-Brown PCM1794A,108
iBasso,DX200,2x ESS ES9028PRO,108
FX-Audio,DAC-SQ3,ESS ES9038Q2M,108
Sennheiser,HDV 820,ESS ES9018,108
Pro-Ject,Pre Box DS2,AKM AK4490EQ,108
Geshelli,ENOG2 BAL,AKM AK4493EQ,107
Musiland,MU2 Plus,Cirrus Logic CS43130,107
Audiophonics,ES9038Q2M,ESS ES9038Q2M,107
Music Hall,dac15.2,TI Burr-Brown PCM1796,107
RME,Babyface Pro FS,AKM AK4413EQ / ESS ES9017,107
Mytek,Stereo192-DSD,ESS ES9016,107
Schiit,Modi 3 USB,AKM AK4490EQ,107
Topping,D30,Cirrus Logic CS4398,107
JDS Labs,EL DAC II,AKM AK4493EQ,107
JDS Labs,Element II,AKM AK4493EQ,106
Topping,DX3 Pro,2x AKM AK4493EQ,106
xDuoo,TA-10,AKM AK4490EQ,106
Monoprice,Monolith THX,2x AKM AK4493EQ,106
JDS Labs,EL DAC USB,AKM AK4490EQ,106
Creative,Sound BlasterX G6,Cirrus Logic CS43131,106
Bryston,BDA-2,2x AKM AK4399,106
LG,G5 Hi-Fi Plus,ESS ES9028C2M,106
Topping,D10,ESS ES9018K2M,106
Zorloo,ZuperDAC-S,ESS ES9018K2M,106
NuPrime,uDSD,ESS ES9010K2M,105
Creative,Sound BlasterX AE-5,ESS ES9016K2M,105
Musical Fidelity,V90-DAC,TI Burr-Brown PCM1795,105
LG,G7 ThinQ Std DAC,Qualcomm WCD9341,105
Apogee,Groove,ESS ES9018K2M,105
Schiit,Modi 3 SPDIF,AKM AK4490EQ,105
Benchmark,DAC1,Analog Devices AD1853,105
Cowon,Plenue P2,AKM AK4497EQ,105
Mytek,Liberty,ESS ES9018K2M,105
Marantz,SA-10,Marantz MMM Discrete 1-bit,105
Topping,D30 SPDIF,Cirrus Logic CS4398,105
Orchard Audio,Gala,2x TI Burr-Brown PCM1794A,104
Lynx,Hilo,Cirrus Logic CS4398,104
Topping,NX4 DSD,ESS ES9038Q2M,104
EarMen,Tradutto,ESS ES9038Q2M,104
Klipsch,Heritage Headphone Amp,ESS ES9018K2M,103
Gustard,A20H Balanced,2x AKM AK4497EQ,103
Denafrips,Ares II,Discrete R-2R 24-bit Ladder,103
Black Lion,Sparrow DAC,ESS ES9018,103
Holo Audio,Cyan XLR,Discrete R-2R Ladder + Discrete DSD,103
T+A,DAC 8 XLR,4x TI Burr-Brown PCM1795 + 1-bit DSD,103
Grace Design,SDAC Balanced,AKM AK4452,102
SMSL,M100,AKM AK4452,102
SMSL,SU-8,2x ESS ES9038Q2M,102
Chord,Mojo USB,Xilinx Artix-7 FPGA (WTA Pulse Array),102
NextDrive,Spectra X,ESS ES9018Q2C,102
Monoprice,HTP-1 2.7V,AKM AK4493EQ,102
NAD,D3045,AKM AK4452,102
Asus,Xonar U7 MKII,Cirrus Logic CS4398,102
NuForce,DAC-80,ESS ES9016 / AKM,102
Focusrite,Scarlett 2i2,Cirrus Logic CS4272,102
SMSL,Sanskrit 10th S/PDIF,AKM AK4490EQ,101
Micromega,MyDAC,Cirrus Logic CS4351,101
Meizu,HiFi Pro Dongle,Cirrus Logic CS43131,101
Hidizs,S3 Pro,ESS ES9281C PRO,101
Mark Levinson,No 360S,2x TI Burr-Brown PCM1704,101
NAD,M10,ESS ES9028,101
Woo Audio,WA11 Topaz,ESS ES9018K2M,101
Helm,Bolt,ESS ES9281A PRO,100
Cambridge Audio,DacMagic 100,Wolfson WM8742,100
Melokin,DA9.1,ESS ES9038PRO,100
Gustard,A20H RCA,2x AKM AK4497EQ,100
Emotiva,RMC-1,AKM AK4490EQ,100
Dosmix,Dongle,Qualcomm WHS9415,100
EVGA,Nu Audio Pro,AKM AK4493EQ,100
Pro-Ject,Pre Box S2 Digital,2x ESS ES9038Q2M,100
FiiO,Q5s,2x AKM AK4493EQ,100
Apple,USB-C Dongle,Cirrus Logic CS46L41,99
Cambridge Audio,DacMagic Plus Bal,2x Wolfson WM8740,99
Essence,HDACC II-4K,ESS ES9018,99
Audient,iD4,AKM AK4396 / Cirrus Logic,99
SPL,Phonitor X New,AKM AK4490EQ (DAC768xs),99
Denon,AVR-X3600H,AKM AK4458VN,99
iBasso,DX120 USB,AKM AK4495EQ,98
SMSL,VMV D3,4x TI Burr-Brown PCM1704U-J,98
Oppo,HA-2SE,ESS ES9028Q2M,98
EVGA,Nu Audio,AKM AK4493EQ,98
Meizu,HiFi Dongle,Cirrus Logic CS43131,98
Radsone,EarStudio HUD100,AKM AK4377,98
Arcam,AVR850,Cirrus Logic CS42528,98
Emotiva,XMC-1,TI Burr-Brown DSD1796,98
Grace Design,SDAC,AKM AK4452,98
Denon,AVR-X3700H,AKM AK4458VN / TI PCM5102A,98
Musical Fidelity,MX-DAC,TI Burr-Brown PCM1795,97
Asus,Xonar Essence STX II,TI Burr-Brown PCM1792A,97
KORG,DS-DAC-100,Cirrus Logic CS4398,97
FX-Audio,DAC-X7,AKM AK4490EQ,97
Pioneer,VSX-LX504,AKM AK4458,97
Musiland,MU2,Cirrus Logic CS43130,97
Monoprice,HTP-1 4.0V,AKM AK4493EQ,97
Anthem,MRX1120,AKM AK4458,97
Denon,AVR-X4700H,AKM AK4458VN / TI PCM5102A,97
Samsung,USB-C Dongle,Realtek ALC4042 / CS46L41,97
Audioengine,D3,AKM AK4396,96
JDS Labs,OL DAC,AKM AK4490EQ,96
Schiit,Jotunheim AK4490,2x AKM AK4490EQ,96
NAD,M17 V2,Wolfson WM8741 / ESS,96
Linn,Majik DS-1,Wolfson WM8741,96
Musetec,MH-DA005,2x ESS ES9038PRO,96
Behringer,UMC204HD -3dB,Cirrus Logic CS4272,96
Zorloo,Ztella MQA,ESS ES9281C PRO,95
Lyngdorf,TDAI-3400,Equibit Direct Digital PWM,95
PS Audio,NuWave,TI Burr-Brown PCM1798 / ESS ES9010K2M,95
Schiit,Bifrost AKM,AKM AK4490EQ,95
SMSL,M10 RCA,2x AKM AK4497EQ,95
JDS Labs,Element DAC,TI Burr-Brown PCM5102A,94
Pioneer,SC-61 Toslink,ESS ES9006,94
iFi Audio,micro iDSD,2x TI Burr-Brown DSD1793,94
HiFiBerry,DAC2 HD,TI Burr-Brown PCM1796,94
Sony,NW-WM1A Bal,Sony S-Master HX (CXD3778GF),94
Musiland,MU1,Cirrus Logic CS43130,93
Parasound,Zdac v.2,Analog Devices AD1853,93
Anthem,MRX520 AVR,AKM AK4458,93
iFi Audio,micro iDSD Black Label,2x TI Burr-Brown DSD1793,93
Allo,BOSS V1.2,TI Burr-Brown PCM5122,93
iFi Audio,nano iDSD Black Label,TI Burr-Brown DSD1793,93
Pioneer,XPA-700,ESS ES9018K2M,93
iBasso,DC02,AKM AK4490EQ,93
Beresford,TC-7520,TI Burr-Brown PCM1716,93
Parasound,NewClassic 200 Pre,TI Burr-Brown PCM1798,93
Panasonic,DP-UB820,AKM AK4458VN,92
Schiit,Modi 2 Uber,AKM AK4490EQ,92
Chord,Chordette,Xilinx Spartan FPGA (WTA Pulse Array),92
FiiO,K3,AKM AK4452,92
HTC,USB-C Headphone Adapter,Cirrus Logic CS42L42,92
HiFiBerry,DAC+ Pro,TI Burr-Brown PCM5122,92
Marantz,AV7705,AKM AK4458VN,92
TempoTec,Sonata HD,Realtek ALC4042,92
Sonos,Connect,Cirrus Logic CS4398 / CS4350,92
HiFiBerry,DAC+ Pro XLR,TI Burr-Brown PCM5122,92
Yamaha,WXA-50,ESS ES9006AS,92
Marantz,AV8805,AKM AK4490EQ,92
iFi Audio,nano iOne,TI Burr-Brown DSD1793,91
Gigabyte,Z390 MB,Realtek ALC1220-VB,91
Sabaj,DA3,2x ESS ES9018Q2C,91
Google,Chromecast Audio,AKM AK4430,91
Audeze,Deckard,TI Burr-Brown PCM5102A,91
Creative,Sound Blaster X-Fi HD,AKM AK4396,91
Paradigm,PW-Link,AKM AK4452,91
Hidizs,Sonata HD II,Realtek ALC4042,91
Matrix Audio,HPA-3U,Cirrus Logic CS4398,91
LH Labs,Geek Out V2 Pro,ESS ES9018AQ2M,91
NAD,C658,ESS ES9028,90
Arcam,AV40,ESS ES9026PRO,90
Radsone,EarStudio ES100,2x AKM AK4375a,90
SMSL,iDEA,ESS ES9018Q2C,90
Creative,Sound Blaster Omni 5.1,Creative SB1560,90
HiFi Anniversary,TDA1541A,Philips TDA1541A (16-bit R-2R),90
Sony,STR-ZA1100ES,TI Burr-Brown PCM1690 / AKM,90
Audiophonics,I-Sabre V4,ESS ES9023,90
xDuoo,XA-10,2x AKM AK4493EQ,90
Sony,NW-A105 DAP,Sony S-Master HX (CXD3778GF),89
Google,Pixel V1 Dongle,Qualcomm WCD9335,89
Samsung,Galaxy S8+,Cirrus Logic CS47L93 / WCD9341,89
Wyred 4 Sound,DAC-2v2 SE,ESS ES9038PRO,89
iFi Audio,ZEN DAC,TI Burr-Brown DSD1793,89
AudioQuest,DragonFly Red,ESS ES9016,89
Schiit,Asgard 3 AK4490,AKM AK4490EQ,89
CEntrance,DACport HD,AKM AK4490EQ,88
Sony,UDA-1,TI Burr-Brown PCM1795,88
xDuoo,Link,ESS ES9118EC,88
Bluesound,Node (2021),TI Burr-Brown PCM5242,88
        """.trimIndent(),
        """
Bluesound,Node 2i,TI Burr-Brown PCM5122,88
Peachtree,Nova300,ESS ES9018K2M,87
HP,Laptop,Realtek HD Audio Codec,87
Peachtree,NovaPre,ESS ES9016,87
Denon,AVR-X6700H,AKM AK4458VN / TI PCM5102A,87
DSPeaker,Anti-Mode 2.0,AKM AK4396,87
CEntrance,HiFi-M8 V2,AKM AK4493EQ,87
Amazon,Echo Link Amp,Undisclosed (Integrated Class-D),87
Pi 2 Design,502DAC,TI Burr-Brown PCM5122,86
Schiit,Yggdrasil,4x Analog Devices AD5791BRUZ (Multibit),86
Ciunas,ISO-DAC,AKM AK4490 / Undisclosed,86
Yamaha,RX-A1080,ESS ES9007S,86
iTead,PiFi DAC+,TI Burr-Brown PCM5122,86
Google,Pixel V2 Dongle,Synaptics / Realtek USB-C Codec,86
EarMen,Sparrow,ESS ES9281PRO,85
Amazon,Basics DAC,Cirrus Logic CS8416 + OEM DAC,85
Audio-GD,Master 7 Singularity XLR,8x TI Burr-Brown PCM1704UK (R-2R),85
Nanomesher,NanoSound DAC2,TI Burr-Brown PCM5122,85
Soekris,dac1421,Discrete R-2R 27-bit Sign-Magnitude Ladder,85
NAD,T777 V3 HDMI,TI Burr-Brown PCM1795 / PCM1690,85
Totaldac,d1-six,Discrete R-2R Ladder (Vishay Foil),84
Schiit,Jotunheim,2x AKM AK4490EQ / AD5547 Multibit,84
Sony,HAP-S1,TI Burr-Brown PCM1795,84
Encore,mDSD,ESS ES9010K2M,84
Audio-GD,DAC-19,2x TI Burr-Brown PCM1704UK (R-2R),84
Audinate,Dante AVIO,Audinate Ultimo + Integrated Codec,84
dbx,DriveRack VENU360,Cirrus Logic CS4382A,84
IOTAVX,SA3,Wolfson WM8524,83
Gigabyte,B8 Motherboard,Realtek ALC892 / ALC887,83
PS Audio,Sprout,Wolfson WM8742 / ESS ES9016,83
Acoustic Power,APL1,Undisclosed (Car Audio DSP),83
Topping,MX3,TI Burr-Brown PCM5102A,83
IQaudio,Pi-DAC Pro,TI Burr-Brown PCM5242,83
Aiyima,DAC-A5 Pro,ESS ES9018K2M,83
Loxjie,D20,AKM AK4497EQ,83
Schiit,Modi Multibit,Analog Devices AD5547CRUZ (Multibit),82
FiiO,K5 Pro,AKM AK4493EQ,82
HiBy,R6 Pro,2x ESS ES9028Q2M,82
JBL,Active 1,Undisclosed (Studio DSP/Crossover),82
Beresford,Caiman SEG,Wolfson WM8716 / ESS,82
Nobsound,NS-DAC3,TI Burr-Brown DSD1792 / AKM AK4490,81
SPL,Phonitor X,AKM AK4490EQ (DAC192),81
SMSL,AD18,CS8422 + TAS5508C (FDA Direct Digital),81
Marantz,SR6014,AKM AK4458VN,80
SMSL,Sanskrit 10th USB,AKM AK4490EQ,80
Amazon,Fire 7,MediaTek MT6323,80
AOIDE,DAC II,ESS ES9018K2M,80
Denon,AVR-4306,TI Burr-Brown PCM1791A,79
Minidsp,U-DAC8,AKM AK4440,78
Generic,WM8740 DAC Board,Wolfson WM8740,78
M-Audio,AIR Hub,Undisclosed (USB Audio Codec),78
Breeze Audio,ES9018,ESS ES9018K2M,78
Razer,USB-C Dongle,ESS ES9281 / Custom Codec,78
Klipsch,PowerGate,TI Burr-Brown PCM5102A,77
Micca,OriGen G2,Cirrus Logic CS4392,76
Cyrus,soundKey,Undisclosed (Integrated DAC/Amp),76
Audio-GD,NFB-2 (192),2x Wolfson WM8741,76
PS Audio,DirectStream DAC,Xilinx Spartan-6 FPGA (1-bit DSD),76
Speaka,USB DAC,Savitech SA9023 + ESS ES9023 / Realtek,75
KEiiD,KD-W01,Undisclosed (BT/Wi-Fi Codec),75
Peavey,USB-P,TI Burr-Brown PCM2704 / PCM2902,74
Pioneer,VSX-LX303,AKM AK4458,74
Schiit,Modi 2,AKM AK4396,74
Arcam,AVR10,ESS ES9026PRO,74
Denon,AVR-X3500H,AKM AK4458VN,74
Venture Electronics,Odyssey HD,Realtek ALC5686,73
Zhaolu,DAC with Oritek,Analog Devices AD1852 / CS4398,72
Vantec,NBA-120U,C-Media CM106,70
iFi Audio,hip-dac,TI Burr-Brown DSD1793,70
Arcam,AVR390 HDMI,Cirrus Logic CS42528,70
Generic,${'$'}4 DAC,OEM CS8416 + Integrated DAC,69
Schiit,Modi 1,AKM AK4396,69
Ayre,Codex,ESS ES9018,68
Furutech,ADL GT40,Cirrus Logic CS4270,65
FiiO,D5,TI Burr-Brown PCM2704,65
Audio-GD,R2R-11,Discrete R-2R Ladder (DA-8),65
Enermax,Genie,C-Media USB Audio Codec,63
Woo Audio,WA7 Fireflies + WA7tp,TI Burr-Brown PCM5102A,63
Airist Audio,R-2R DAC,Discrete R-2R 24-bit Ladder,62
Hegel,H95,AKM AK4490EQ,61
NAD,D 7050,Zetex Direct Digital PWM (DDFA),59
PS Audio,Stellar Gain Cell DAC,ESS ES9010K2M,58
Audio-GD,NFB-28.28,ESS ES9028PRO,55
NAD,T 758 V3 AVR,TI Burr-Brown PCM1690 / AKM,53
Behringer,UMC204HD,Cirrus Logic CS4272,48
Dell,XPS 8930 Realtek HD,Realtek ALC3861,43
MHDT,Pagoda,TI Burr-Brown PCM1704 (NOS R-2R + Tube),37
Fostex,HP-A3,AKM AK4390,
Fostex,HP-A4,TI Burr-Brown PCM1792A,
Fostex,HP-A4BL,TI Burr-Brown PCM1792A,
Fostex,HP-A7,AKM AK4392,
Fostex,HP-A8,AKM AK4399,
Fostex,HP-A8MK2,AKM AK4490EQ,
Fostex,HP-P1,AKM AK4480,
Fostex,PC100USB,TI Burr-Brown PCM2704,
Fostex,PC100USB-HR2,TI Burr-Brown PCM5102A,
Fostex,FS-3DA,TI Burr-Brown PCM5102,
SMSL,SU-1,AKM AK4493S,
SMSL,SU-9 Pro,ESS ES9039MSPRO,
SMSL,SU-9 Ultra,AKM AK4191 + AK4499EX,
SMSL,SU-10,2x ESS ES9038PRO,
SMSL,SU-X,2x ESS ES9039MSPRO,
SMSL,D-6,2x AKM AK4493S,
SMSL,D-6s,ESS ES9039Q2M,
SMSL,D200,ROHM BD34352EKV,
SMSL,D400EX,AKM AK4191 + 2x AK4499EX,
SMSL,D400ES,ESS ES9039MSPRO,
SMSL,D400 Pro,AKM AK4191 + AK4499EX,
SMSL,DO100,2x ESS ES9038Q2M,
SMSL,DO100 Pro,2x ESS ES9039Q2M,
SMSL,DO200,2x ESS ES9068AS,
SMSL,DO200 MKII,2x ESS ES9068AS,
SMSL,DO200 Pro,12x Cirrus Logic CS43131,
SMSL,DO300,ESS ES9039MSPRO,
SMSL,DO300EX,AKM AK4191 + AK4499EX,
SMSL,DO400,ESS ES9039MSPRO,
SMSL,DL100,4x Cirrus Logic CS43131,
SMSL,DL200,ESS ES9039Q2M,
SMSL,DL300,AKM AK4191 + AK4499EX,
SMSL,DL400,ESS ES9039MSPRO,
SMSL,C100,AKM AK4493S,
SMSL,C200,ESS ES9038Q2M,
SMSL,C200 Pro,ESS ES9039Q2M,
SMSL,M3,Cirrus Logic CS4398,
SMSL,M8A,ESS ES9038Q2M,
SMSL,M200,AKM AK4497EQ,
SMSL,M300 MKII,AKM AK4497EQ,
SMSL,M300 SE,Cirrus Logic CS43131,
SMSL,M500 MKIII,ESS ES9038PRO,
SMSL,PS100,ESS ES9023,
SMSL,PS200,ESS ES9039Q2M,
SMSL,RAW-MDA1,2x ESS ES9039Q2M,
SMSL,RAW-DAC1,AKM AK4191 + AK4499EX,
SMSL,RAW Pro-DAC1,ESS ES9039MSPRO,
SMSL,RAW-HA1,Cirrus Logic CS43131,
SMSL,R100,2x Analog Devices AD1861-J (R-2R),
SMSL,VMV D1se,ESS ES9038PRO,
SMSL,VMV D1se2,ESS ES9039MSPRO,
SMSL,VMV D2,AKM AK4499EQ,
SMSL,VMV D2R,ROHM BD34301EKV,
SMSL,VMV D3R,ROHM BD34301EKV,
SMSL,Sanskrit 10th MKIII,AKM AK4493S,
SMSL,D10,2x Cirrus Logic CS43131,
SMSL,D12,AKM AK4493S,
SMSL,DS100,Cirrus Logic CS43131,
SMSL,DS200,2x Cirrus Logic CS43131,
SMSL,PO100 AK,AKM AK4493S,
SMSL,AL200,Cirrus Logic CS43131,
SMSL,AO300,Cirrus Logic CS43131,
SMSL,PL200,AKM AK4499EX,
Fosi Audio,ZD3,ESS ES9039Q2M,
Fosi Audio,ZH3,AKM AK4493SEQ,
Fosi Audio,K7,AKM AK4493SEQ,
Fosi Audio,Q6,AKM AK4493S,
Fosi Audio,SK02,ESS ES9038Q2M,
Fosi Audio,GR40,ESS ES9028Q2M,
Fosi Audio,DS1,ESS ES9038Q2M,
Fosi Audio,DS2 (2022),2x ESS ES9018K2M,
Fosi Audio,DS2 (2024),2x Cirrus Logic CS43131,
Fosi Audio,K5 Pro Gaming,TI NE5532 + CM6642 / Integrated 24-bit DAC,
Fosi Audio,Q4,MS8412 + SA9023 / Integrated 24-bit DAC,
Fosi Audio,Q5,TI Burr-Brown PCM5102A,
Fosi Audio,S3,ESS Sabre Balanced Streamer DAC,
Fosi Audio,MC331,Integrated 24-bit/192kHz DAC + Tube Amp,
Fosi Audio,DA2120A,CM6642 + TI TAS5352A,
Fosi Audio,DA2120C,CM6642 + TI TAS5352A,
Fosi Audio,DAP Neo,Cirrus Logic CS43198,
Topping,DX1,AKM AK4493S,
Topping,DX1 II,AKM AK4493S / Next-Gen Delta-Sigma,
Topping,DX5 II,2x ESS ES9039Q2M,
Topping,DX9,AKM AK4499EQ,
Topping,DX9 Discrete,1-bit PSRM Discrete DAC,
Topping,D50 III,2x ESS ES9039Q2M,
Topping,D70 Pro SABRE,ESS ES9039SPRO,
Topping,D70 Pro OCTO,8x Cirrus Logic CS43198,
Topping,D90LE,ESS ES9038PRO,
Topping,D90 III Sabre,2x ESS ES9039SPRO,
Topping,D90 III Discrete,1-bit PSRM Discrete DAC,
Topping,D900,1-bit PSRM Discrete DAC,
Topping,Centaurus,Discrete R-2R 24-bit Ladder (Holo Audio Modules),
Topping,E30 II,2x AKM AK4493S,
Topping,E30 II Lite,AKM AK4493S,
Topping,E70,ESS ES9028PRO,
Topping,E70 Velvet,AKM AK4499EX,
Topping,G5,ESS ES9068AS,
Topping,MX3s,AKM AK4377,
Topping,MX5,ESS ES9018Q2M,
Topping,DM7,ESS ES9038PRO (8-channel),
Topping,E2x2,Audio Interface Delta-Sigma DAC,
Topping,BC3,ESS ES9018Q2C,
FX-Audio,DAC-X3,Cirrus Logic CS4344,
FX-Audio,DAC-X3 Pro,ESS ES9023,
FX-Audio,DAC-X6,Cirrus Logic CS4398,
FX-Audio,DAC-X6 MKII,ESS ES9018K2M,
FX-Audio,DAC-X7S,ESS ES9038Q2M,
FX-Audio,DAC-SQ5,TI Burr-Brown PCM1794A,
FX-Audio,DAC-SQ5J,TI Burr-Brown PCM1794A,
FX-Audio,DAC-SQ6,ESS ES9018K2M,
FX-Audio,DAC-D01,ESS ES9038Q2M,
FX-Audio,DA06,2x AKM AK4493,
FX-Audio,DR07,AKM AK4493,
FX-Audio,DS07,ESS ES9068AS,
FX-Audio,FX01,TI Burr-Brown PCM5102A,
FX-Audio,FX03,ESS ES9028Q2M,
FX-Audio,DAC-A10,ESS ES9038Q2M,
FX-Audio,D802C Pro,STA326 (FDA Direct Digital),
FX-Audio,D2160,TAS5614LA + TAS5548 (FDA Direct Digital),
Suca Audio,Q3 Pro,MS8412 + SA9023 / NE5532,
Suca Audio,Q4,ESS ES9018K2M,
Suca Audio,Q5N,ESS ES9018K2M,
Suca Audio,Q5 Pro,ESS ES9018K2M,
Suca Audio,Q5 Plus,ESS ES9018K2M,
Suca Audio,Q6 Pro,ESS ES9038Q2M,
Suca Audio,Q8,ESS ES9038Q2M,
Suca Audio,Q11,ESS ES9038Q2M + AKM AK4493 (Dual Switchable),
Suca Audio,Q11 Pro,ESS ES9039Q2M + AKM AK4493 (Dual Switchable),
Suca Audio,DAC T1,ESS ES9018K2M (+ Tube Pre),
Suca Audio,DAC T1 Pro,ESS ES9038Q2M (+ Tube Pre),
Suca Audio,Tube M2,ESS ES9038Q2M (+ Tube Stage),
Suca Audio,HP-01,ESS ES9038Q2M,
Suca Audio,HP-02,ESS ES9038Q2M,
Suca Audio,V1 Pro,ESS ES9018K2M,
iFi Audio,ZEN DAC V2,TI Burr-Brown DSD1793,
iFi Audio,ZEN DAC 3,TI Burr-Brown DSD1793,
iFi Audio,ZEN DAC Signature,TI Burr-Brown DSD1793,
iFi Audio,ZEN DAC Signature V2,TI Burr-Brown DSD1793,
iFi Audio,ZEN Air DAC,TI Burr-Brown DSD1793,
iFi Audio,ZEN One Signature,TI Burr-Brown DSD1793,
iFi Audio,ZEN One Studio,TI Burr-Brown DSD1793,
iFi Audio,ZEN Blue,ESS Sabre ES9023,
iFi Audio,ZEN Blue V2,ESS Sabre ES9023,
iFi Audio,ZEN Blue 3,ESS Sabre ES9023,
iFi Audio,hip-dac 2,TI Burr-Brown DSD1793,
iFi Audio,hip-dac 3,TI Burr-Brown DSD1793,
iFi Audio,UNO,ESS ES9219MQ/Q,
iFi Audio,GO link,ESS ES9219MQ/Q,
iFi Audio,GO link Max,2x ESS ES9219MQ/Q,
iFi Audio,GO blu,Cirrus Logic CS43131,
iFi Audio,GO bar,Cirrus Logic CS43131,
iFi Audio,GO bar Kensei,Cirrus Logic CS43131,
iFi Audio,xDSD,TI Burr-Brown DSD1793,
iFi Audio,xDSD Gryphon,TI Burr-Brown DSD1793,
iFi Audio,micro iDSD Signature,2x TI Burr-Brown DSD1793,
iFi Audio,iDSD Diablo,2x TI Burr-Brown DSD1793,
iFi Audio,iDSD Diablo 2,2x TI Burr-Brown DSD1793,
iFi Audio,NEO iDSD,TI Burr-Brown DSD1793,
iFi Audio,NEO iDSD 2,TI Burr-Brown DSD1793,
iFi Audio,NEO Stream,TI Burr-Brown DSD1793,
iFi Audio,Pro iDSD,4x TI Burr-Brown DSD1793,
iFi Audio,Pro iDSD Signature,4x TI Burr-Brown DSD1793,
iFi Audio,iDSD Valkyrie,4x TI Burr-Brown DSD1793,
AudioQuest,DragonFly v1.0,ESS ES9023,
AudioQuest,DragonFly v1.2,ESS ES9023,
AudioQuest,DragonFly Black v1.5,ESS ES9010,
AudioQuest,DragonFly Cobalt,ESS ES9038Q2M,
xDuoo,XD05,AKM AK4490EQ,
xDuoo,XD05 Basic,AKM AK4490EQ / ESS ES9018K2M,
xDuoo,XD05 Basic 2,Cirrus Logic CS43131,
xDuoo,XD05 Plus,AKM AK4493EQ,
xDuoo,XD05 Plus 2,AKM AK4493SEQ,
xDuoo,XD05 Bal,2x ESS ES9038Q2M,
xDuoo,XD05 Bal 2,2x ESS ES9038Q2M,
xDuoo,XD05 Pro,Modular (ESS ES9039SPRO / AK4499EX / ROHM BD34301EKV),
xDuoo,XD05T,2x ESS ES9039Q2M (+ Dual Tube),
xDuoo,XP-2 Pro,AKM AK4452,
xDuoo,XP-2 Bal,ESS ES9018K2M,
xDuoo,Poke,AKM AK4490EQ,
xDuoo,Poke II,2x Cirrus Logic CS43198,
xDuoo,Link2,ESS ES9118EC,
xDuoo,Link2 Bal,2x Cirrus Logic CS43131,
xDuoo,Link2 Max,2x Cirrus Logic CS43131,
xDuoo,Link3,2x Cirrus Logic CS43131,
xDuoo,LINK10,2x Cirrus Logic CS43131,
xDuoo,XA-02,ESS ES9039Q2M,
xDuoo,TA-10R,AKM AK4493EQ,
xDuoo,TA-22,2x ESS ES9038Q2M,
xDuoo,TA-30,ESS ES9038Q2M,
xDuoo,TA-32,Modular (ROHM BD34301EKV / ESS / AKM),
xDuoo,MU-601,ESS ES9018K2M,
xDuoo,MU-602,ESS ES9018K2M,
        """.trimIndent(),
        """
xDuoo,MU-603,ESS ES9018K2M (Tube BT),
xDuoo,MU-604,2x ESS ES9018K2M,
xDuoo,MU-605,ESS ES9018K2M (BT),
xDuoo,XQ-50 Pro,ESS ES9018K2M,
xDuoo,XQ-50 Pro2,ESS ES9018K2M,
xDuoo,XQ-50 Pro3,ESS ES9018K2M,
xDuoo,MH-02,Cirrus Logic CS43131,
xDuoo,DM-01,Cirrus Logic CS43131,
xDuoo,DT-01,ESS ES9038Q2M,
Denafrips,Ares,Discrete R-2R 24-bit Ladder,
Denafrips,Ares 12th,Discrete R-2R 24-bit Ladder,
Denafrips,Ares 12th-1,Discrete R-2R 24-bit Ladder,
Denafrips,Ares 15th,Discrete R-2R 24-bit Ladder,
Denafrips,Enyo,Discrete R-2R 24-bit Ladder,
Denafrips,Enyo 15th,Discrete R-2R 24-bit Ladder,
Denafrips,Pontus,Discrete R-2R 24-bit Ladder,
Denafrips,Pontus II,Discrete R-2R 24-bit Ladder,
Denafrips,Pontus II 12th,Discrete R-2R 24-bit Ladder,
Denafrips,Pontus II 12th-1,Discrete R-2R 24-bit Ladder,
Denafrips,Pontus 15th,Discrete R-2R 24-bit Ladder,
Denafrips,Venus,Discrete R-2R 24-bit Ladder,
Denafrips,Venus II,Discrete R-2R 24-bit Ladder,
Denafrips,Venus II 12th,Discrete R-2R 24-bit Ladder,
Denafrips,Venus 15th,Discrete R-2R 24-bit Ladder,
Denafrips,Terminator,Discrete R-2R 26-bit Ladder,
Denafrips,Terminator II,Discrete R-2R 26-bit Ladder,
Denafrips,Terminator II 12th,Discrete R-2R 26-bit Ladder,
Denafrips,Terminator 15th,Discrete R-2R 26-bit Ladder,
Denafrips,Terminator Plus,Discrete R-2R 26-bit Ladder,
Denafrips,Terminator Plus 12th,Discrete R-2R 26-bit Ladder,
Musician,Delphinus,Discrete R-2R 24-bit Ladder (FPGA),
Musician,Draco,Discrete R-2R 24-bit Ladder (FPGA),
Musician,Pegasus,Discrete R-2R 24-bit Ladder (FPGA),
Musician,Pegasus II,Discrete R-2R 24-bit Ladder (FPGA),
Musician,Aquarius,Discrete R-2R 24-bit Ladder (FPGA),
Musician,Taurus,Discrete R-2R 24-bit Ladder (FPGA),
TEAC,UD-H01,2x TI Burr-Brown PCM1795,
TEAC,UD-301,2x TI Burr-Brown PCM1795,
TEAC,UD-301-X,2x TI Burr-Brown PCM1795,
TEAC,UD-501,2x TI Burr-Brown PCM1795,
TEAC,UD-503,2x AKM AK4490EQ,
TEAC,UD-505,2x AKM AK4497EQ,
TEAC,UD-505-X,2x ESS ES9038Q2M,
TEAC,UD-507,TEAC TRDD 5 Discrete Delta-Sigma,
TEAC,UD-701N,TEAC Discrete Delta-Sigma (FPGA),
TEAC,NT-503,2x AKM AK4490EQ,
TEAC,NT-505,2x AKM AK4497EQ,
TEAC,NT-505-X,2x ESS ES9038Q2M,
TEAC,HA-P50,TI Burr-Brown PCM5102,
TEAC,HA-P90SD,TI Burr-Brown PCM1795,
TEAC,HA-501 / AI-301DA,TI Burr-Brown PCM1795,
TEAC,AI-303,Integrated 32-bit/384kHz Delta-Sigma DAC,
Denon,DA-10,TI Burr-Brown PCM1795,
Denon,DA-300USB,TI Burr-Brown PCM1795 (Advanced AL32),
Denon,DA-310USB,TI Burr-Brown PCM1795 (Advanced AL32 Plus),
Denon,DNP-800NE,TI Burr-Brown PCM1795,
Denon,DNP-2000NE,4x ESS ES9018K2M (Ultra AL32),
Denon,PMA-900HNE,ESS ES9018K2M,
Denon,PMA-1700NE,TI Burr-Brown PCM1795,
Denon,PMA-2500NE,TI Burr-Brown PCM1795,
Denon,PMA-A110,4x TI Burr-Brown PCM1795,
Denon,PMA-3000NE,4x ESS ES9018K2M,
Denon,AVR-X3800H,TI Burr-Brown PCM5102A,
Denon,AVR-X4800H,TI Burr-Brown PCM5102A,
Denon,AVC-X6800H,ESS ES9017S,
Denon,AVC-A1H,ESS ES9018K2M (10x),
JDS Labs,ODAC (Rev A),ESS ES9023,
JDS Labs,ODAC Rev B,ESS ES9023,
JDS Labs,Atom DAC 2,ESS ES9018K2M,
JDS Labs,Element III MK2,ESS ES9018K2M,
JDS Labs,Element IV,ESS ES9018K2M,
Woo Audio,WA7 Fireflies (2nd Gen),ESS ES9018K2M,
Woo Audio,WA7 Fireflies (3rd Gen),ESS ES9018K2M,
Woo Audio,WA8 Eclipse,ESS ES9018K2M,
Woo Audio,Tube Mini,ESS Sabre 32-bit + Dual Subminiature Tubes,
Woo Audio,WDS-1,TI Burr-Brown PCM1795,
Shanling,UA1,ESS ES9218P,
Shanling,UA1 Pro,ESS ES9219C,
Shanling,UA1 Plus,2x Cirrus Logic CS43131,
Shanling,UA2,ESS ES9038Q2M,
Shanling,UA2 Plus,ESS ES9038Q2M,
Shanling,UA3,AKM AK4493SEQ,
Shanling,UA4,ESS ES9069Q,
Shanling,UA5,2x ESS ES9038Q2M,
Shanling,UA6,4x Cirrus Logic CS43131,
Shanling,UP2,ESS ES9218P,
Shanling,UP4,2x ESS ES9218P,
Shanling,UP4 (2022),2x ESS ES9219C,
Shanling,UP5,2x ESS ES9219C,
Shanling,H2,Cirrus Logic CS43198,
Shanling,H5,2x AKM AK4493SEQ,
Shanling,H7,AKM AK4191 + AK4499EX,
Shanling,EH1,Cirrus Logic CS43198,
Shanling,EH2,Discrete R-2R 24-bit Ladder,
Shanling,EH3,ESS ES9039PRO,
Shanling,EM5,AKM AK4493EQ,
Shanling,EM7,ESS ES9038PRO,
Shanling,EA5,AKM AK4493EQ,
Shanling,EA5 Plus,AKM AK4493EQ,
Shanling,SCD1.3,AKM AK4191 + AK4499EX,
Shanling,Onix Alpha XI1,2x Cirrus Logic CS43198,
Cayin,RU6,Discrete R-2R 24-bit Ladder,
Cayin,RU7,Discrete 1-bit Resistor Network,
Cayin,RU9,2x AKM AK4493SEQ (+ Nutube 6P1),
Cayin,iDAC-6,2x AKM AK4490EQ,
Cayin,iDAC-6 MK2,ESS ES9028PRO,
Cayin,iDAC-8,2x AKM AK4191 + AK4499EX,
Cayin,DAC11,TI Burr-Brown PCM1792A,
Cayin,CS-100DAC,2x ESS ES9028PRO,
Cayin,N3Pro,2x AKM AK4493EQ,
Cayin,N3Ultra,2x AKM AK4493S,
Cayin,N7,Discrete 1-bit Resistor Network,
Cayin,N8ii,2x ROHM BD34301EKV,
Aiyima,DAC-A1,ESS ES9018K2M,
Aiyima,DAC-A2,ESS ES9018K2M / CM6642,
Aiyima,DAC-A2 Pro,ESS ES9018K2M,
Aiyima,DAC-A3,ESS ES9038Q2M,
Aiyima,DAC-A4,ESS ES9018K2M,
Aiyima,DAC-A7,ESS ES9038Q2M,
Aiyima,DAC-A8,ESS ES9038Q2M,
Aiyima,DAC-A10,ESS ES9038Q2M,
Aiyima,D20,AKM + ESS Dual DAC Architecture,
Aiyima,T8,ESS ES9018K2M (+ Tube Pre),
Aiyima,T9,MS8412 / Integrated 24-bit DAC (+ Tube Amp),
Aiyima,T9 Pro,ESS ES9018K2M (+ Tube Amp),
Aiyima,T10,ESS ES9018K2M (+ Tube Pre),
Aiyima,D03,CS8422 + TAS5548 (FDA),
Aiyima,D05,CS8422 + TAS5548 (FDA),
Aiyima,H1,ESS ES9038Q2M,
Aiyima,H2,ESS ES9038Q2M,
Aiyima,H3,ESS ES9038Q2M,
Aiyima,H4,Cirrus Logic CS43131,
Eversolo,DAC-Z6,2x ESS ES9068AS,
Eversolo,DAC-Z8,ESS ES9038PRO,
Eversolo,DAC-Z10,2x AKM AK4191 + AK4499EX (Dual Mono),
Eversolo,DAC-R8,OriginR2R Discrete 5+20-bit Ladder + 1-bit DSD (FPGA),
Eversolo,DMP-A6,2x ESS ES9038Q2M,
Eversolo,DMP-A6 Master Edition,2x ESS ES9038Q2M,
Eversolo,DMP-A6 Gen 2,2x ESS ES9038Q2M,
Eversolo,DMP-A6 Master Edition Gen 2,2x ESS ES9038Q2M,
Eversolo,DMP-A8,AKM AK4191EQ + AK4499EX,
Eversolo,DMP-A8 Gen 2,AKM AK4191EQ + AK4499EXEQ,
Eversolo,DMP-A8 Master Edition Gen 2,AKM AK4191EQ + AK4499EXEQ,
Eversolo,DMP-A10,ESS ES9039PRO,
Eversolo,Play / Play CD Edition,AKM AK4493SEQ,
Eversolo,SA200,AKM AK4497,
Gustard,X12,ESS ES9018,
Gustard,X20 Pro,2x ESS ES9028PRO,
Gustard,X22,ESS ES9038PRO,
Gustard,X26 III,2x ESS ES9039SPRO,
Gustard,X30,4x ESS ES9039SPRO,
Gustard,A20H,2x AKM AK4497EQ,
Gustard,A22,2x AKM AK4499EQ,
Gustard,A26,2x AKM AK4499EX + AK4191,
Gustard,R26,Discrete R-2R 24-bit Ladder + 1-bit DSD,
Gustard,R26 II,Discrete R-2R 26-bit Ladder + 1-bit DSD,
Gustard,Audalytic DR70 / DR70N,Discrete R-2R Ladder,
Gustard,Audalytic AH90,AKM AK4499EX + AK4191,
Gustard,DR80 / DR80N,Discrete R-2R Ladder,
WiiM,Mini,TI Burr-Brown PCM5121,
WiiM,Pro,TI Burr-Brown PCM5121,
WiiM,Pro Plus,AKM AK4493SEQ,
WiiM,Ultra,ESS ES9038Q2M,
WiiM,Amp,ESS ES9018K2M,
WiiM,Amp Pro,ESS ES9038Q2M,
WiiM,Amp Ultra,ESS ES9039Q2M,
FiiO,E10K,TI Burr-Brown PCM5102,
FiiO,E10K-TC,TI Burr-Brown PCM5102,
FiiO,K3 (2021 / New K3),ESS ES9038Q2M,
FiiO,K5 Pro ESS,ESS ES9038Q2M,
FiiO,K7 / K7 BT,2x AKM AK4493SEQ,
FiiO,K9,2x ESS ES9068AS,
FiiO,K9 AKM,AKM AK4191EQ + AK4499EX,
FiiO,K9 Pro,AKM AK4499EQ,
FiiO,K9 Pro ESS,2x ESS ES9038PRO,
FiiO,K11,Cirrus Logic CS43198,
FiiO,K11 R2R,Discrete R-2R 24-bit Ladder,
FiiO,K13 R2R,Discrete R-2R 24-bit Ladder,
FiiO,K15,2x AKM AK4497S,
FiiO,K17,AKM AK4191EQ + 2x AK4499EX,
FiiO,K17 R2R,Discrete R-2R PRO Ladder,
FiiO,K19,2x ESS ES9039SPRO,
FiiO,R7,ESS ES9068AS,
FiiO,R9,2x ESS ES9038PRO,
FiiO,S15,AKM AK4191EQ + AK4499EX,
FiiO,Q1 Mark II,AKM AK4452,
FiiO,Q3,AKM AK4462,
FiiO,Q3 MQA,AKM AK4452,
FiiO,Q5,2x AKM AK4490EN,
FiiO,Q7,ESS ES9038PRO,
FiiO,Q11,Cirrus Logic CS43198,
FiiO,Q15,AKM AK4191EQ + AK4499EX,
FiiO,KA1,ESS ES9281AC PRO,
FiiO,KA2,2x Cirrus Logic CS43131,
FiiO,KA3,ESS ES9038Q2M,
FiiO,KA5,2x Cirrus Logic CS43198,
FiiO,KA11,Cirrus Logic CS43131,
FiiO,KA13,2x Cirrus Logic CS43131,
FiiO,KA15,2x Cirrus Logic CS43198,
FiiO,KA17,2x ESS ES9069Q,
FiiO,BTR3K,2x AKM AK4376A,
FiiO,BTR5,2x ESS ES9218P,
FiiO,BTR5 (2021),2x ESS ES9219C,
FiiO,BTR7,2x ESS ES9219C,
FiiO,BTR11,BES2700 (Integrated BT DAC),
FiiO,BTR13,2x Cirrus Logic CS43131,
FiiO,BTR15,2x ESS ES9219MQ,
FiiO,BTR17,2x ESS ES9069Q,
FiiO,BTA30,AKM AK4490,
FiiO,BTA30 Pro,ESS ES9038Q2M,
FiiO,BR13,ESS ES9018K2M,
FiiO,BR15,Discrete R-2R 24-bit Ladder,
FiiO,JA11,KT02H20,
FiiO,DM13,2x Cirrus Logic CS43198,
FiiO,DM15 R2R,Discrete R-2R 24-bit Ladder,
FiiO,DP11,Cirrus Logic CS43198,
Moondrop,Click,Realtek ALC5686,
Moondrop,Dawn (3.5mm / 4.4mm),2x Cirrus Logic CS43131,
Moondrop,Dawn Pro,2x Cirrus Logic CS43131,
Moondrop,Dawn Pro 2,2x Cirrus Logic CS43198,
Moondrop,Moonriver 2,2x Cirrus Logic CS43198,
Moondrop,Moonriver 2 Ti,2x Cirrus Logic CS43198,
Moondrop,Echo-A,Integrated 32-bit/384kHz USB-C DAC,
Moondrop,Echo-B,Integrated 32-bit/384kHz USB-C DSP DAC,
Moondrop,FreeDSP / FreeDSP Pro,Integrated USB-C DSP DAC,
Moondrop,Discdream / Discdream 2,Cirrus Logic CS43131,
Moondrop,Discdream 2 Ultra,2x Cirrus Logic CS43131,
Moondrop,MIAD01,2x Cirrus Logic CS43131,
Kaiboer,DAC-A8,2x ESS ES9039PRO,
Kaiboer,DAC-K9,2x ESS ES9039PRO,
Kaiboer,DMP-A7 Pro AKM Edition,AKM AK4191 + AK4499EX,
Kaiboer,DMP-A7 Pro ESS Edition,ESS ES9039PRO,
Kaiboer,DMP-K8 Pro,ESS ES9039PRO,
Kaiboer,DMP-K9 Pro,2x ESS ES9039PRO,
Crown,D8B,2x TI Burr-Brown PCM1794 / ESS ES9038Q2M / AKM AK4452VN (by rev),
Crown,D8U,ESS ES9038Q2M,
Matrix Audio,X-SABRE 3,ESS ES9038PRO,
Matrix Audio,Element i2,ESS ES9038Q2M,
Matrix Audio,Element M,ESS ES9028PRO,
Matrix Audio,Element M2,ESS ES9028PRO,
Matrix Audio,Element X2,ESS ES9038PRO,
Matrix Audio,Element X2 Pure,2x ESS ES9039PRO,
Matrix Audio,mini-i 3,ESS ES9038Q2M,
Matrix Audio,mini-i 4,ESS ES9039Q2M,
Matrix Audio,mini-i Pro 4,ESS ES9039Q2M,
Matrix Audio,TS-1,2x AKM AK4493SEQ,
Matrix Audio,MS-1,2x AKM AK4191 + AK4499EX,
JNet,DA500,24-bit/192kHz Optical/Coax/USB DAC (Undisclosed),
JNet,JN06,24-bit/192kHz BT 5.0 DAC (Undisclosed),
Ladder,Czerny,Discrete R-2R 24-bit Ladder (FPGA),
Ladder,Schumann,Discrete R-2R 24-bit Ladder (FPGA),
Ladder,Brahms,Discrete R-2R 24-bit Ladder (FPGA),
Audioengine,D1,AKM AK4396,
Audioengine,D1P,AKM AK4493 / AK4396,
Audioengine,D2,TI Burr-Brown PCM1792,
Audioengine,B-Fi,ESS ES9023,
Audioengine,A2+ (USB Speaker),TI Burr-Brown PCM2704C,
Audioengine,A2+ Wireless (USB Speaker),TI Burr-Brown PCM2704C,
Audioengine,A2+ Next Gen (USB-C Speaker),TI Burr-Brown PCM5100A / 24-bit USB DAC,
Audioengine,A2+ Gen 3 (USB-C Speaker),TI Burr-Brown PCM5100A,
Audioengine,HD3 (USB Speaker),TI Burr-Brown PCM5102A,
Audioengine,HD3 Next Gen (USB-C Speaker),TI Burr-Brown PCM5102A,
Audioengine,HD4 (USB Speaker),TI Burr-Brown PCM5102A,
Audioengine,HD4 Next Gen (USB-C Speaker),TI Burr-Brown PCM5102A,
        """.trimIndent()
    )
}
