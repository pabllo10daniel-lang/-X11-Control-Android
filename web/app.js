const connection = document.querySelector("#connection");
const browserMessage = document.querySelector("#browserMessage");
const connectButton = document.querySelector("#connect");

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
  item.append(label, input);
  stages.append(item);
});

const supportsWebHid = "hid" in navigator;
if (supportsWebHid) {
  browserMessage.textContent = "Este navegador oferece a API WebHID. A compatibilidade do dispositivo e do sistema ainda precisa ser validada.";
} else {
  browserMessage.textContent = "Este navegador não oferece WebHID. Em muitos celulares Android, o Chrome não libera acesso direto às interfaces HID; a conexão pelo site pode não ser possível.";
}

connectButton.addEventListener("click", async () => {
  if (!supportsWebHid) {
    connection.textContent = "Conexão direta indisponível neste navegador. O APK continua sendo a alternativa para Android.";
    return;
  }
  try {
    const devices = await navigator.hid.requestDevice({
      filters: [
        { vendorId: 0x1D57, productId: 0xFA60 },
        { vendorId: 0x1D57, productId: 0xFA55 }
      ]
    });
    if (!devices.length) {
      connection.textContent = "Nenhum dispositivo foi selecionado.";
      return;
    }
    connection.textContent = `Dispositivo selecionado: ${devices[0].productName || "USB HID"}. Protocolo ainda não validado; nenhum comando foi enviado.`;
  } catch (error) {
    connection.textContent = error.name === "NotFoundError" ? "Seleção cancelada." : `Não foi possível selecionar o dispositivo: ${error.message}`;
  }
});

// Nenhum relatório de configuração é enviado nesta prévia. Primeiro precisamos
// validar a interface HID e portar o protocolo com confirmação de leitura/ACK.
