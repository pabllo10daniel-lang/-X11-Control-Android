/* X11 Araújo Web — pure protocol builders. No USB/HID I/O in this file. */
(() => {
  "use strict";

  const SENSOR_CODES = [
    0xFFFFFF,
    1,2,3,4,5,6,8,9,10,11,12,14,15,16,17,18,19,21,22,23,
    24,25,27,28,29,30,31,32,34,35,36,37,38,39,41,42,43,44,45,47,
    48,49,50,51,52,54,55,56,57,58,59,61,62,63,64,65,67,68,69,70,
    71,72,74,75,76,77,78,79,81,82,83,84,85,87,88,89,90,91,92,94,
    95,96,97,98,99,101,102,103,104,105,107,108,109,110,111,112,114,115,116,117,
    118,119,121,122,123,124,125,127,128,129,130,131,132,134,135,136,137,138,139,141,
    142,143,144,145,147,148,149,150,151,152,154,155,156,157,158,159,161,162,163,164,
    165,167,168,169,170,171,172,174,175,176,177,178,179,181,182,183,184,185,187,188,
    189,190,191,192,194,195,196,197,198,199,201,202,203,204,205,207,208,209,210,211,
    212,214,215,216,217,218,219,221,222,223,224,225,227,228,229,230,231,232,234,235,
    118,119,121,122,123,124,125,127,128,129,130,131,132,134,135,136,137,138,139,141
  ];

  function checksum(bytes, start, end) {
    let sum = 0;
    for (let i = start; i <= end; i++) sum = (sum + bytes[i]) & 0xFFFF;
    return [(sum >>> 8) & 0xFF, sum & 0xFF];
  }

  function dpiToStep(dpi) {
    if (!Number.isInteger(dpi) || dpi < 50 || dpi > 22000 ||
        dpi % (dpi <= 10000 ? 50 : 100) !== 0) {
      throw new RangeError("DPI inválido. Use passos de 50 até 10.000 e de 100 acima disso.");
    }
    return dpi <= 10000 ? dpi / 50 : dpi / 100 + 100;
  }

  function encodeStep(step) {
    if (!Number.isInteger(step) || step < 1 || step > 320) throw new RangeError("Estágio DPI fora do intervalo.");
    if (step <= 200) return [SENSOR_CODES[step], 0, 0];
    if (step <= 220) return [SENSOR_CODES[step], 1, 0];
    if (step <= 300) return [SENSOR_CODES[step - 100], 0, 1];
    return [Math.round((100 * (step - 100)) / (42.55 * 4)), 1, 1];
  }

  function buildDpiReport(stages, activeStage, angleSnap, rippleControl, colors) {
    if (!Array.isArray(stages) || stages.length !== 6) throw new TypeError("Informe exatamente seis estágios DPI.");
    if (!Number.isInteger(activeStage) || activeStage < 1 || activeStage > 6) throw new RangeError("Estágio ativo inválido.");
    if (!Array.isArray(colors) || colors.length !== 6 ||
        colors.some(c => !Array.isArray(c) || c.length !== 3 || c.some(v => !Number.isInteger(v) || v < 0 || v > 255))) {
      throw new TypeError("Informe seis cores RGB válidas.");
    }

    const report = new Uint8Array(56);
    report.set([0x04, 0x38, 0x01, angleSnap ? 1 : 0, rippleControl ? 1 : 0], 0);
    let enabledMask = 0;
    let highMask = 0;
    stages.forEach((dpi, i) => {
      const [code, lowFlag, highFlag] = encodeStep(dpiToStep(dpi));
      enabledMask |= (1 << i);
      if (highFlag) highMask |= (1 << i);
      report[8 + i] = code & 0xFF;
      report[16 + i] = lowFlag;
      const [r,g,b] = colors[i];
      report.set([r,g,b], 25 + i * 3);
    });
    report[5] = enabledMask;
    report[6] = highMask;
    report[7] = highMask;
    report[24] = activeStage;
    // Two hidden X11 slots remain disabled; factory defaults use sensor code 0.
    report[14] = 0;
    report[15] = 0;
    report[22] = 0;
    report[23] = 0;
    report[49] = 0x02;
    const [hi, lo] = checksum(report, 3, 49);
    report[50] = hi;
    report[51] = lo;
    return report;
  }

  function buildPollingReport(hz) {
    const codes = {125:0x08, 250:0x04, 500:0x02, 1000:0x01};
    const code = codes[hz];
    if (!code) throw new RangeError("Polling rate deve ser 125, 250, 500 ou 1000 Hz.");
    return Uint8Array.from([0x06,0x09,0x01,code,(~code)&0xFF,0,0,0,0]);
  }

  function buildLightingReport({mode=0,speed=6,brightness=8,red=0,green=255,blue=0,sleepMinutes=1,deepSleepMinutes=10,debounce=4}={}) {
    if (!Number.isInteger(mode) || mode < 0 || mode > 6) throw new RangeError("Modo de iluminação inválido.");
    if (!Number.isInteger(speed) || speed < 4 || speed > 8) throw new RangeError("Velocidade inválida (4 a 8).");
    if (!Number.isInteger(brightness) || brightness < 1 || brightness > 8) throw new RangeError("Brilho inválido (1 a 8).");
    for (const v of [red,green,blue]) if (!Number.isInteger(v) || v < 0 || v > 255) throw new RangeError("Cor RGB inválida.");
    for (const v of [sleepMinutes,deepSleepMinutes]) if (!Number.isInteger(v) || v < 1 || v > 60) throw new RangeError("Temporizador deve estar entre 1 e 60 minutos.");
    if (!Number.isInteger(debounce) || debounce < 2 || debounce > 25) throw new RangeError("Debounce deve estar entre 2 e 25.");
    const report = new Uint8Array(15);
    report.set([0x05,0x0F,0x01,(mode << 4),((deepSleepMinutes & 0xF0) | (9-speed)),(((deepSleepMinutes & 0x0F) << 4) | ((mode === 1 || mode === 5) ? brightness : 8)),red,green,blue,sleepMinutes,debounce]);
    const [hi,lo] = checksum(report,3,10);
    report[11]=hi; report[12]=lo;
    return report;
  }


  function buildButtonMapReport(visibleActions) {
    const actionCodes = {
      off:[0x01,0,0], left:[0x02,0,0], right:[0x03,0,0], middle:[0x04,0,0],
      back:[0x05,0,0], forward:[0x06,0,0], double_click:[0x07,0,0], fire:[0x08,0,0],
      scroll_up:[0x09,0,0], scroll_down:[0x0A,0,0], dpi_cycle:[0x0D,0,0],
      dpi_up:[0x0E,0,0], dpi_down:[0x0F,0,0], media_player:[0x15,0,0],
      play_pause:[0x18,0,0], mute:[0x1A,0,0], volume_up:[0x1B,0,0],
      volume_down:[0x1C,0,0], browser_forward:[0x20,0,0], browser_back:[0x21,0,0],
      browser_home:[0x25,0,0]
    };
    if (!Array.isArray(visibleActions) || visibleActions.length !== 5 ||
        visibleActions.some(action => !Object.hasOwn(actionCodes, action)) ||
        !visibleActions.includes("left")) throw new RangeError("Configure cinco ações válidas e mantenha pelo menos um clique esquerdo.");
    const entries = Array.from({length:18}, () => [0x01,0,0]);
    [0,1,2].forEach(i => entries[i] = actionCodes[visibleActions[i]]);
    entries[5] = [0x0D,0,0];
    entries[6] = actionCodes[visibleActions[3]];
    entries[7] = actionCodes[visibleActions[4]];
    entries[16] = [0x09,0,0];
    entries[17] = [0x0A,0,0];
    const report = new Uint8Array(59);
    report.set([0x08,0x3B,0x01]);
    entries.forEach((entry,index) => report.set(entry,3+index*3));
    const [hi,lo] = checksum(report,3,56);
    report[57]=hi; report[58]=lo;
    return report;
  }

  function validateButtonMapReport(report) {
    if (!(report instanceof Uint8Array) || report.length !== 59 ||
        report[0] !== 0x08 || report[1] !== 0x3B || report[2] !== 0x01) return false;
    const [hi,lo]=checksum(report,3,56);
    return report[57]===hi && report[58]===lo;
  }

  function readRequest(reportId, totalLength, flag=1) {
    if (![0x04,0x05,0x06,0x0B].includes(reportId)) throw new RangeError("Relatório de leitura não permitido.");
    const expected = ({0x04:56,0x05:15,0x06:9,0x0B:8})[reportId];
    if (totalLength !== expected || (flag !== 0 && flag !== 1)) throw new RangeError("Parâmetros de leitura inválidos.");
    return Uint8Array.from([0xA0,reportId,totalLength,0,flag,0,0,0]);
  }

  function validateReport(report, expectedId, expectedLength) {
    if (!(report instanceof Uint8Array) || report.length !== expectedLength ||
        report[0] !== expectedId || report[1] !== expectedLength || report[2] !== 0x01) return false;
    if (expectedId === 0x04) {
      const [hi,lo] = checksum(report,3,49);
      return report[50] === hi && report[51] === lo && report[49] === 0x02;
    }
    if (expectedId === 0x05) {
      const [hi,lo] = checksum(report,3,10);
      return report[11] === hi && report[12] === lo;
    }
    return expectedId === 0x06 && [0x08,0x04,0x02,0x01].includes(report[3]) && report[4] === ((~report[3])&0xFF);
  }

  function decodePollingReport(report) {
    if (!(report instanceof Uint8Array) || report.length !== 9 || report[0] !== 0x06 || report[1] !== 9 || report[2] !== 1) return null;
    return ({0x08:125,0x04:250,0x02:500,0x01:1000})[report[3]] || null;
  }

  function decodeLightingReport(report) {
    if (!(report instanceof Uint8Array) || report.length !== 15 || report[0] !== 0x05 || report[1] !== 15 || report[2] !== 1) return null;
    const [hi,lo] = checksum(report,3,10);
    if (report[11] !== hi || report[12] !== lo) return null;
    const mode = report[3] >>> 4;
    const speedCode = report[4] & 0x0F;
    const brightness = report[5] & 0x0F;
    const deepSleep = (report[4] & 0xF0) | ((report[5] & 0xF0) >>> 4);
    const sleep = report[9], debounce = report[10];
    if (mode > 6 || speedCode < 1 || speedCode > 5 || brightness < 1 || brightness > 8 ||
        deepSleep < 1 || deepSleep > 60 || sleep < 1 || sleep > 60 || debounce < 2 || debounce > 25 ||
        ((mode !== 1 && mode !== 5) && brightness !== 8)) return null;
    return {mode,speed:9-speedCode,brightness,red:report[6],green:report[7],blue:report[8],sleepMinutes:sleep,deepSleepMinutes:deepSleep,debounce};
  }

  function decodeDpiReport(report) {
    if (!(report instanceof Uint8Array) || report.length !== 56 || report[0] !== 0x04 || report[1] !== 0x38 || report[2] !== 1) return null;
    const [hi,lo] = checksum(report,3,49);
    if (report[50] !== hi || report[51] !== lo) return null;
    const mask = report[5], count = mask.toString(2).replace(/0/g,"").length;
    if (count < 1 || count > 6 || mask !== (1 << count)-1) return null;
    const activeStage = report[24];
    if (activeStage < 1 || activeStage > count) return null;
    const stages = [];
    for (let i=0;i<count;i++) {
      const code=report[8+i], low=report[16+i], high=(report[6] & (1<<i)) !== 0;
      let step;
      if (high && low===0) {
        const idx=SENSOR_CODES.findIndex((v,index)=>index>=121 && index<=200 && v===code);
        if (idx<0) return null;
        step=idx+100;
      } else if (high && low===1) step=Math.round(code*170.2/100+100);
      else if (!high && low===1) {
        const idx=SENSOR_CODES.findIndex((v,index)=>index>=201 && index<=220 && v===code);
        if (idx<0) return null;
        step=idx;
      } else if (!high && low===0) {
        const idx=SENSOR_CODES.findIndex((v,index)=>index<=200 && v===code);
        if (idx<0) return null;
        step=idx;
      } else return null;
      const dpi=step<=200 ? step*50 : (step-100)*100;
      if (dpi<50 || dpi>22000) return null;
      stages.push(dpi);
    }
    const colors = Array.from({length:6}, (_, index) => [
      report[25 + index * 3], report[26 + index * 3], report[27 + index * 3]
    ]);
    return {stages,activeStage,angleSnap:(report[3]&1)!==0,rippleControl:(report[4]&1)!==0,colors};
  }

  window.X11Protocol = Object.freeze({checksum,dpiToStep,encodeStep,buildDpiReport,buildPollingReport,buildLightingReport,buildButtonMapReport,validateButtonMapReport,readRequest,validateReport,decodePollingReport,decodeLightingReport,decodeDpiReport});
})();