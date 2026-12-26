# RAW compatibility

Photo Editor develops RAW files locally with the bundled LibRaw decoder. The extension is only an
import hint: when a provider does not expose a useful filename, or a camera is newer than the app,
the decoder is still attempted after normal bitmap decoding fails. No supported-camera list is
used as a gatekeeper.

Known import hints cover DNG; Canon CR2/CR3/CRW; Nikon NEF/NRW; Sony ARW/SRF/SR2; Fujifilm RAF;
Olympus ORF; Panasonic RW2; Leica RWL; Pentax PEF/PTX; Sigma X3F; Hasselblad 3FR/FFF; Phase One
IIQ; and several additional LibRaw containers. Actual development depends on the LibRaw version,
the camera firmware and the file being intact. A recognised filename makes the editor prefer
sensor-data development over an embedded JPEG preview; it is not a claim that every model in a
family is supported.

For a new or unusual camera, import the original file directly. A file identified as RAW
is first offered to the sensor decoder. On a suitable GLES 3.1 device the editor tries the
GPU pipeline. It can use the native LibRaw pipeline on GLES 3.0 or after a failed initial
GPU decode. The project records the engine and development controls. A different engine or
GPU driver can produce different colour and noise characteristics.

A JPEG or PNG with an incorrect RAW label can still open as a regular photo if the platform
identifies the raster format. A DNG that only offers a thumbnail cannot silently replace
the sensor source of a RAW project. If development fails, keep the original and try a compatible
DNG conversion on a copy. ZIP export preserves the original and development settings.

The installed-app tests use a generated RGGB DNG without an embedded JPEG. They exercise exposure,
reopening, cropping and exporting on both graphics paths. They cannot establish compatibility
with every proprietary container or camera firmware.

The unit tests cover family detection and the importer always keeps an unknown extension eligible
for the decoder fallback. Device/camera regression samples can be added without changing the app's
acceptance policy.
