const connection = document.querySelector("#connection");
const browserMessage = document.querySelector("#browserMessage");
const connectButton = document.querySelector("#connect");
const notice = document.querySelector("#browserNotice");

const VID = 0x1D57;
const DEVICES = [
  { productId: 0xFA60, label: "receptor 2.4 GHz" },
  { productId: 0xFA55, label: "conexão USB com fio" }
];

const dpiDefaults = [400, 800, 1200, 1600, 2400, 3200];
const stages = document.querySelector("#dpiStages");
dpiDefaults.forEach((dpi, index) => {
  const item = document.createElement("div");
  item.className = "stage";
  const label = document.createElement("label");
  label.textContent = `ESTÁGIO 0${index + 1}`;
  const input = document.createElement("input");
  input.type = "number";
  input.min = "50";
  input.max = "22000";
  input.step = "50";
  input.value = String(dpi);
  input.setAttribute("aria-label", `DPI do estágio ${index + 1}`);
  input.addEventListener("change", () => {
    const value = Number(input.value);
    if (!Number.isInteger(value) || value < 50 || value > 22000) {
      input.setCustomValidity("Use um valor inteiro entre 50 e 22.000.");
      input.reportValidity();
      return;
    }
    input.setCustomValidity("");
    showPreviewOnly("DPI");
  });
  item.append(label, input);
  stages.append(item);
});

function showPreviewOnly(setting) {
  connection.textContent = `${setting}: valor alterado na prévia. Ainda não foi enviado ao mouse.`;
}

document.querySelector("#polling").addEventListener("click", (event) => {
  const button = event.target.closest("button");
  if (!button) return;
  document.querySelectorAll("#polling button").forEach((item) => item.classList.remove("selected"));
  button.classList.add("selected");
  showPreviewOnly("Polling rate");
});

document.querySelector("#lightColor").addEventListener("input", () => showPreviewOnly("Iluminação"));

const secure = window.isSecureContext;
const supportsWebHid = "hid" in navigator;
const isAndroid = /Android/i.test(navigator.userAgent);

if (!secure) {
  browserMessage.textContent = "Abra o site por HTTPS. APIs de hardware exigem um contexto seguro.";
} else if (!supportsWebHid && isAndroid) {
  browserMessage.textContent = "Este Android/navegador não disponibiliza WebHID. A interface abre, mas não consegue conversar diretamente com o X11 neste aparelho. O APK continua sendo a alternativa.";
  notice.classList.add("warning");
} else if (!supportsWebHid) {
  browserMessage.textContent = "WebHID não está disponível. Use um navegador Chromium compatível em computador.";
  notice.classList.add("warning");
} else {
  browserMessage.textContent = "WebHID está disponível. Podemos selecionar o dispositivo e inspecionar seus descritores; isso ainda não confirma o modelo nem o protocolo.";
}

function describeCollections(device) {
  return (device.collections || []).map((collection, index) => {
    const inputIds = (collection.inputReports || []).map((report) => report.reportId);
    const outputIds = (collection.outputReports || []).map((report) => report.reportId);
    const featureIds = (collection.featureReports || []).map((report) => report.reportId);
    return `Coleção ${index + 1}: uso ${collection.usagePage}/${collection.usage}; input [${inputIds.join(", ")}]; output [${outputIds.join(", ")}]; feature [${featureIds.join(", ")}]`;
  }).join(" | ");
}

connectButton.addEventListener("click", async () => {
  if (!secure) {
    connection.textContent = "Conexão bloqueada: abra esta página em HTTPS.";
    return;
  }
  if (!supportsWebHid) {
    connection.textContent = isAndroid
      ? "WebHID não está disponível neste Android/navegador. Nenhum acesso USB foi tentado e nenhum comando foi enviado."
      : "Este navegador não oferece WebHID. Nenhum comando foi enviado.";
    return;
  }

  connectButton.disabled = true;
  try {
    const devices = await navigator.hid.requestDevice({
      filters: DEVICES.map(({ productId }) => ({ vendorId: VID, productId }))
    });
    if (!devices.length) {
      connection.textContent = "Nenhum dispositivo foi selecionado.";
      return;
    }

    const device = devices[0];
    const kind = DEVICES.find((item) => item.productId === device.productId)?.label || "dispositivo USB";
    const collections = describeCollections(device);
    connection.textContent =
      `${device.productName || "Dispositivo HID"} selecionado (${kind}; VID ${device.vendorId.toString(16)} / PID ${device.productId.toString(16)}). ` +
      `${collections || "O navegador não expôs coleções HID."} Nenhuma interface foi aberta e nenhum relatório/comando foi enviado. A seleção ainda não confirma que é um Attack Shark X11.`;
  } catch (error) {
    connection.textContent = error.name === "NotFoundError"
      ? "Seleção cancelada."
      : `Não foi possível selecionar o dispositivo: ${error.message}`;
  } finally {
    connectButton.disabled = false;
  }
});

// Nesta fase não abrimos o HID nem enviamos SET_FEATURE/OUTPUT.
// A próxima etapa depende de validar suporte por plataforma, descritores,
// semântica dos relatórios e confirmação ACK do protocolo X11.
