import UIKit
import AVFoundation
import Photos
import MobileCoreServices

@objc(SLMMediaCapture) class SLMMediaCapture: CDVPlugin, UIImagePickerControllerDelegate, UINavigationControllerDelegate {

    private var currentCallbackId: String?
    private var currentAction: String = ""
    private var audioRecorder: AVAudioRecorder?
    private var audioFilePath: URL?
    private var maxDuration: TimeInterval = 30

    // MARK: - captureImage

    @objc(captureImage:)
    func captureImage(command: CDVInvokedUrlCommand) {
        currentCallbackId = command.callbackId
        currentAction = "image"

        DispatchQueue.main.async {
            guard UIImagePickerController.isSourceTypeAvailable(.camera) else {
                let result = CDVPluginResult(status: CDVCommandStatus_ERROR, messageAs: "Camara no disponible")
                self.commandDelegate.send(result, callbackId: command.callbackId)
                return
            }

            let picker = UIImagePickerController()
            picker.sourceType = .camera
            picker.mediaTypes = [kUTTypeImage as String]
            picker.delegate = self
            self.viewController.present(picker, animated: true)
        }
    }

    // MARK: - captureVideo

    @objc(captureVideo:)
    func captureVideo(command: CDVInvokedUrlCommand) {
        currentCallbackId = command.callbackId
        currentAction = "video"

        let params = command.arguments[0] as? [String: Any] ?? [:]
        let duration = params["duration"] as? TimeInterval ?? 30
        let quality = params["quality"] as? Int ?? 1

        DispatchQueue.main.async {
            guard UIImagePickerController.isSourceTypeAvailable(.camera) else {
                let result = CDVPluginResult(status: CDVCommandStatus_ERROR, messageAs: "Camara no disponible")
                self.commandDelegate.send(result, callbackId: command.callbackId)
                return
            }

            let picker = UIImagePickerController()
            picker.sourceType = .camera
            picker.mediaTypes = [kUTTypeMovie as String]
            picker.videoMaximumDuration = duration
            picker.videoQuality = quality == 0 ? .typeLow : .typeHigh
            picker.delegate = self
            self.viewController.present(picker, animated: true)
        }
    }

    // MARK: - captureAudio

    @objc(captureAudio:)
    func captureAudio(command: CDVInvokedUrlCommand) {
        currentCallbackId = command.callbackId
        currentAction = "audio"

        let params = command.arguments[0] as? [String: Any] ?? [:]
        maxDuration = params["duration"] as? TimeInterval ?? 30

        commandDelegate.run {
            do {
                let audioSession = AVAudioSession.sharedInstance()
                try audioSession.setCategory(.playAndRecord, mode: .default)
                try audioSession.setActive(true)

                let fileName = "slm_audio_\(Int(Date().timeIntervalSince1970 * 1000)).m4a"
                let filePath = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent(fileName)
                self.audioFilePath = filePath

                let settings: [String: Any] = [
                    AVFormatIDKey: Int(kAudioFormatMPEG4AAC),
                    AVSampleRateKey: 44100.0,
                    AVNumberOfChannelsKey: 1,
                    AVEncoderAudioQualityKey: AVAudioQuality.high.rawValue
                ]

                self.audioRecorder = try AVAudioRecorder(url: filePath, settings: settings)
                self.audioRecorder?.record(forDuration: self.maxDuration)

                // Esperar la duracion maxima y luego detener
                DispatchQueue.main.asyncAfter(deadline: .now() + self.maxDuration + 0.5) {
                    self.stopAudioRecording()
                }

            } catch {
                let result = CDVPluginResult(status: CDVCommandStatus_ERROR, messageAs: "Error iniciando grabacion: \(error.localizedDescription)")
                self.commandDelegate.send(result, callbackId: command.callbackId)
            }
        }
    }

    private func stopAudioRecording() {
        guard let recorder = audioRecorder, recorder.isRecording else {
            sendAudioResult()
            return
        }
        recorder.stop()
        sendAudioResult()
    }

    private func sendAudioResult() {
        guard let callbackId = currentCallbackId, let filePath = audioFilePath else { return }

        commandDelegate.run {
            let fileManager = FileManager.default
            var fileSize: UInt64 = 0
            if let attrs = try? fileManager.attributesOfItem(atPath: filePath.path) {
                fileSize = attrs[.size] as? UInt64 ?? 0
            }

            let mediaFile: [String: Any] = [
                "name": filePath.lastPathComponent,
                "fullPath": filePath.absoluteString,
                "type": "audio/m4a",
                "size": fileSize,
                "lastModified": Int64(Date().timeIntervalSince1970 * 1000)
            ]

            let result = CDVPluginResult(status: CDVCommandStatus_OK, messageAs: [mediaFile])
            self.commandDelegate.send(result, callbackId: callbackId)
        }
    }

    // MARK: - UIImagePickerControllerDelegate

    func imagePickerController(_ picker: UIImagePickerController, didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]) {
        picker.dismiss(animated: true) {
            self.commandDelegate.run {
                var mediaFile: [String: Any] = [:]

                if self.currentAction == "image" {
                    if let image = info[.originalImage] as? UIImage {
                        let fileName = "slm_capture_\(Int(Date().timeIntervalSince1970 * 1000)).jpg"
                        let filePath = NSTemporaryDirectory() + fileName
                        if let data = image.jpegData(compressionQuality: 0.85) {
                            try? data.write(to: URL(fileURLWithPath: filePath))
                            mediaFile = [
                                "name": fileName,
                                "fullPath": "file://" + filePath,
                                "type": "image/jpeg",
                                "size": data.count,
                                "lastModified": Int64(Date().timeIntervalSince1970 * 1000)
                            ]
                        }
                    }
                } else if self.currentAction == "video" {
                    if let videoURL = info[.mediaURL] as? URL {
                        let fileManager = FileManager.default
                        var fileSize: UInt64 = 0
                        if let attrs = try? fileManager.attributesOfItem(atPath: videoURL.path) {
                            fileSize = attrs[.size] as? UInt64 ?? 0
                        }
                        mediaFile = [
                            "name": videoURL.lastPathComponent,
                            "fullPath": videoURL.absoluteString,
                            "type": "video/mp4",
                            "size": fileSize,
                            "lastModified": Int64(Date().timeIntervalSince1970 * 1000)
                        ]
                    }
                }

                if let callbackId = self.currentCallbackId {
                    if mediaFile.isEmpty {
                        let result = CDVPluginResult(status: CDVCommandStatus_ERROR, messageAs: "No se pudo obtener el archivo")
                        self.commandDelegate.send(result, callbackId: callbackId)
                    } else {
                        let result = CDVPluginResult(status: CDVCommandStatus_OK, messageAs: [mediaFile])
                        self.commandDelegate.send(result, callbackId: callbackId)
                    }
                }
            }
        }
    }

    func imagePickerControllerDidCancel(_ picker: UIImagePickerController) {
        picker.dismiss(animated: true)
        if let callbackId = currentCallbackId {
            let result = CDVPluginResult(status: CDVCommandStatus_ERROR, messageAs: "Usuario cancelo la captura")
            commandDelegate.send(result, callbackId: callbackId)
        }
    }
}
