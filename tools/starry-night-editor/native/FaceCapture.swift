// 洛星遥离线面捕。标准输出仅发送状态与数值。 / Offline tracking emits only status and measurements.
import AVFoundation
import Foundation
import ImageIO
import UniformTypeIdentifiers
import Vision
import simd

private typealias Point = SIMD2<Double>

private func emit(_ line: String) {
    print(line)
    fflush(stdout)
}

// 坐标按实际像素计算，右、下为正。 / Work in pixels with positive x right and y down.
private func pixels(_ region: VNFaceLandmarkRegion2D?, _ size: CGSize) -> [Point] {
    guard let region, region.pointCount > 0 else { return [] }
    return region.pointsInImage(imageSize: size).map { Point($0.x, size.height - $0.y) }
}

private func mean(_ points: [Point]) -> Point {
    points.reduce(.zero, +) / Double(points.count)
}

private struct Eye {
    let lid: [Point]
    let brow: [Point]
    let pupil: Point?

    // 眼角连线消除头部倾斜，闭眼时也能测得近零眼高。
    // Measure perpendicular to the corner line so a tilted, closed lid still measures near zero.
    func measure(across: Point) -> (open: Double, center: Point, gaze: Point?)? {
        guard !brow.isEmpty, let corners = extent(lid, across) else { return nil }
        let axis = (corners.right - corners.left) / corners.width
        let down = Point(-axis.y, axis.x)
        let heights = lid.map { simd_dot($0, down) }
        guard let low = heights.min(), let high = heights.max() else { return nil }
        let open = (high - low) / corners.width
        let center = (corners.left + corners.right) / 2
        guard (0...1).contains(open) else { return nil }
        guard open >= 0.14, let pupil else { return (open, center, nil) }
        let x = simd_dot(pupil - center, axis) / corners.width
        // 眼睑会跟随眼珠上下移动。只用它验证瞳孔，视线以固定的眼角为准。
        // Lids follow the pupil. Use them for bounds only and measure gaze from the corners.
        let y = simd_dot(pupil - center, down) / corners.width
        let inset = (simd_dot(pupil, down) - (low + high) / 2) / corners.width
        let valid = abs(x) <= 0.45 && abs(inset) <= open / 2 + 0.02 && abs(y) <= 0.5
        return (open, center, valid ? Point(x, y) : nil)
    }
}

// 不依赖特征点索引或 Vision 的左右命名。 / Avoid relying on point indices or Vision's side labels.
private func extent(_ contour: [Point], _ across: Point) -> (left: Point, right: Point, width: Double)? {
    func before(_ a: Point, _ b: Point) -> Bool { simd_dot(a, across) < simd_dot(b, across) }
    guard contour.count >= 4, let a = contour.min(by: before), let b = contour.max(by: before) else {
        return nil
    }
    let width = simd_distance(a, b)
    return width >= 6 && width.isFinite ? (a, b, width) : nil
}

private struct Expression {
    let gaze: Point?
    let eyeL, eyeR, browL, browR, mouth: Double

    init?(_ a: Eye, _ b: Eye, _ inner: [Point], _ outer: [Point]) {
        guard a.lid.count >= 4, b.lid.count >= 4, inner.count >= 2 else { return nil }
        let delta = mean(a.lid) - mean(b.lid)
        guard abs(delta.x) >= 12 else { return nil }
        // 本人左眼位于未镜像画面右侧。 / The subject's left eye is on the right in an unmirrored frame.
        let (left, right, across) = delta.x > 0 ? (a, b, delta) : (b, a, -delta)
        guard let l = left.measure(across: across), let r = right.measure(across: across),
              let lips = extent(outer, across) else { return nil }
        eyeL = l.open
        eyeR = r.open
        // 双眼间距比眼睑轮廓宽度更稳定。按参考比例换回眼宽单位，保留每侧独立基准。
        // Interocular distance varies less with lid motion. Express it in nominal eye widths.
        let separation = simd_distance(l.center, r.center)
        guard separation >= 12 else { return nil }
        let horizontal = (l.center - r.center) / separation
        let up = Point(horizontal.y, -horizontal.x)
        let width = separation * 0.4
        browL = simd_dot(mean(left.brow) - l.center, up) / width
        browR = simd_dot(mean(right.brow) - r.center, up) / width
        guard browL > 0, browL <= 2, browR > 0, browR <= 2 else { return nil }
        // 眨眼或两眼估算冲突时放弃视线，不影响眨眼和眉毛通道。
        // Drop gaze on blinks or inconsistent estimates without losing lid and brow signals.
        if let x = l.gaze, let y = r.gaze, simd_distance(x, y) <= 0.22 {
            gaze = (x + y) / 2
        } else {
            gaze = nil
        }
        let axis = (lips.right - lips.left) / lips.width
        let heights = inner.map { simd_dot($0, Point(-axis.y, axis.x)) }
        guard let high = heights.max(), let low = heights.min() else { return nil }
        mouth = (high - low) / lips.width
        guard (0...2).contains(mouth) else { return nil }
    }

    func line(ms: UInt64, confidence: Float, pitch: Double, yaw: Double, roll: Double) -> String {
        // Vision 的正俯仰为低头，正滚转为逆时针。 / Vision pitch is positive down, roll counterclockwise.
        let degrees = 180.0 / Double.pi
        let angles = "\(pitch * degrees) \(yaw * degrees) \(-roll * degrees)"
        let look = gaze.map { "\($0.x) \($0.y)" } ?? "- -"
        // 转头会压缩画面中的双眼间距。只校正这部分透视变化，侧脸最多按 45 度处理。
        // Undo interocular foreshortening. Bound the correction when tracking a near-profile face.
        let scale = cos(min(abs(yaw), .pi / 4))
        return "FACE \(ms) \(confidence) \(angles) \(look) \(eyeL) \(eyeR) \(browL * scale) \(browR * scale) \(mouth)"
    }
}

private func landmarkRequest() -> VNDetectFaceLandmarksRequest {
    let request = VNDetectFaceLandmarksRequest()
    request.revision = VNDetectFaceLandmarksRequestRevision3
    request.constellation = .constellation76Points
    return request
}

private func analyze(_ image: CVPixelBuffer, ms: UInt64) throws -> String {
    let handler = VNImageRequestHandler(cvPixelBuffer: image, orientation: .up)
    let size = CGSize(width: CVPixelBufferGetWidth(image), height: CVPixelBufferGetHeight(image))
    return try analyze(handler, size: size, ms: ms)
}

private func analyze(_ handler: VNImageRequestHandler, size: CGSize, ms: UInt64) throws -> String {
    // 第三版矩形检测提供连续的三个头部角。多人时跳过特征点，绝不任意挑人。
    // Revision 3 gives continuous head angles. Never choose between multiple faces.
    let detect = VNDetectFaceRectanglesRequest()
    detect.revision = VNDetectFaceRectanglesRequestRevision3
    try handler.perform([detect])
    let faces = detect.results ?? []
    guard faces.count <= 1 else { return "STATUS multiple" }
    guard let face = faces.first, let pitch = face.pitch?.doubleValue, let yaw = face.yaw?.doubleValue,
          let roll = face.roll?.doubleValue, pitch.isFinite, yaw.isFinite, roll.isFinite else {
        return "STATUS noface"
    }

    let request = landmarkRequest()
    request.inputFaceObservations = [face]
    try handler.perform([request])
    guard let points = request.results?.first?.landmarks else { return "STATUS noface" }
    let a = Eye(lid: pixels(points.leftEye, size), brow: pixels(points.leftEyebrow, size),
                pupil: pixels(points.leftPupil, size).first)
    let b = Eye(lid: pixels(points.rightEye, size), brow: pixels(points.rightEyebrow, size),
                pupil: pixels(points.rightPupil, size).first)
    let confidence = min(face.confidence, points.confidence)
    guard let expression = Expression(a, b, pixels(points.innerLips, size), pixels(points.outerLips, size)),
          (0...1).contains(confidence) else { return "STATUS noface" }
    return expression.line(ms: ms, confidence: confidence, pitch: pitch, yaw: yaw, roll: roll)
}

// 会话和帧按同一队列串行处理，不保留相机缓冲区。 / Serialize session and frame work. Never retain a frame.
private final class Capture: NSObject, AVCaptureVideoDataOutputSampleBufferDelegate {
    private let queue = DispatchQueue(label: "StarryNight.FaceCapture", qos: .userInitiated)
    private let session = AVCaptureSession()
    private var failures = 0

    func run() -> Never {
        let parent = getppid()
        guard parent > 1 else { exit(0) }
        // 即使授权对话框或相机驱动阻塞，也随编辑器退出。
        // Exit with the editor even while a permission prompt or driver is blocking.
        let watcher = DispatchSource.makeProcessSource(identifier: parent, eventMask: .exit, queue: .global())
        watcher.setEventHandler { _exit(0) }
        watcher.activate()
        guard parent == getppid() else { exit(0) }
        DispatchQueue.global().async {
            while let line = readLine(), line != "stop" {}
            self.queue.async { self.finish(nil) }
        }
        queue.async { self.authorize() }
        withExtendedLifetime(watcher) { dispatchMain() }
    }

    private func authorize() {
        guard let camera = AVCaptureDevice.default(for: .video) else { finish("missing") }
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .denied: finish("denied")
        case .restricted: finish("restricted")
        case .authorized: start(camera)
        case .notDetermined:
            emit("STATUS requesting")
            AVCaptureDevice.requestAccess(for: .video) { granted in
                self.queue.async {
                    guard granted else { self.finish("denied") }
                    self.start(camera)
                }
            }
        @unknown default: finish("failed")
        }
    }

    private func start(_ camera: AVCaptureDevice) {
        emit("STATUS starting")
        guard camera.isConnected else { finish("disconnected") }
        guard let input = try? AVCaptureDeviceInput(device: camera), session.canAddInput(input) else {
            finish("failed")
        }
        session.addInput(input)
        if session.canSetSessionPreset(.hd1280x720) { session.sessionPreset = .hd1280x720 }
        let output = AVCaptureVideoDataOutput()
        output.alwaysDiscardsLateVideoFrames = true
        output.videoSettings = [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA]
        output.setSampleBufferDelegate(self, queue: queue)
        guard session.canAddOutput(output) else { finish("failed") }
        session.addOutput(output)
        guard let connection = output.connection(with: .video) else { finish("failed") }
        if connection.isVideoMirroringSupported {
            connection.automaticallyAdjustsVideoMirroring = false
            connection.isVideoMirrored = false
        }
        let center = NotificationCenter.default
        center.addObserver(self, selector: #selector(lost), name: AVCaptureDevice.wasDisconnectedNotification,
                           object: camera)
        for event in [AVCaptureSession.runtimeErrorNotification, AVCaptureSession.wasInterruptedNotification,
                      AVCaptureSession.didStopRunningNotification] {
            center.addObserver(self, selector: #selector(lost), name: event, object: session)
        }
        session.startRunning()
        guard session.isRunning else { finish("failed") }
        emit("STATUS ready")
    }

    @objc private func lost(_ notification: Notification) {
        queue.async { self.finish("disconnected") }
    }

    private func finish(_ reason: String?) -> Never {
        NotificationCenter.default.removeObserver(self)
        if session.isRunning { session.stopRunning() }
        if let reason { emit("STATUS \(reason)") }
        exit(reason == nil ? 0 : 1)
    }

    func captureOutput(_ output: AVCaptureOutput, didOutput sampleBuffer: CMSampleBuffer,
                       from connection: AVCaptureConnection) {
        autoreleasepool {
            let ms = DispatchTime.now().uptimeNanoseconds / 1_000_000
            do {
                guard let image = CMSampleBufferGetImageBuffer(sampleBuffer) else { throw FrameError.invalid }
                emit(try analyze(image, ms: ms))
                failures = 0
            } catch {
                // 单帧失败暂停跟踪，连续失败释放设备。 / Tolerate an occasional bad frame, fail closed on a streak.
                emit("STATUS noface")
                failures += 1
                if failures >= 5 { queue.async { self.finish("failed") } }
            }
        }
    }
}

private enum FrameError: Error { case invalid }

// 手机画布已转正且未镜像。先限制像素尺寸再解码，不应用 EXIF 旋转。
// The phone canvas is upright and unmirrored. Bound dimensions before decoding and ignore EXIF rotation.
private func analyzeJPEG(_ data: Data, ms: UInt64) throws -> String {
    guard data.starts(with: [0xff, 0xd8, 0xff]), data.suffix(2).elementsEqual([0xff, 0xd9]),
          let source = CGImageSourceCreateWithData(data as CFData, nil),
          CGImageSourceGetType(source) as String? == UTType.jpeg.identifier,
          let properties = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any],
          let width = properties[kCGImagePropertyPixelWidth] as? Int, (1...1280).contains(width),
          let height = properties[kCGImagePropertyPixelHeight] as? Int, (1...1280).contains(height),
          let image = CGImageSourceCreateImageAtIndex(source, 0, [kCGImageSourceShouldCacheImmediately: true] as CFDictionary),
          CGImageSourceGetStatusAtIndex(source, 0) == .statusComplete,
          image.width == width, image.height == height else { throw FrameError.invalid }
    let handler = VNImageRequestHandler(cgImage: image, orientation: .up)
    return try analyze(handler, size: CGSize(width: width, height: height), ms: ms)
}

// 每帧为大端 UInt32 长度和 JPEG。仅在两帧之间允许 EOF，每帧只回复一行。
// Each JPEG follows its big-endian UInt32 length. Allow EOF only between frames and reply once per frame.
private func jpegInput() throws {
    emit("STATUS ready")
    var failures = 0
    while true {
        var header: UInt32 = 0
        let n = fread(&header, 1, 4, stdin)
        if n == 0 && feof(stdin) != 0 && ferror(stdin) == 0 { return }
        let length = Int(UInt32(bigEndian: header))
        guard n == 4, (1...524288).contains(length) else { throw FrameError.invalid }
        try autoreleasepool {
            var data = Data(count: length)
            let bytes = data.withUnsafeMutableBytes { fread($0.baseAddress!, 1, length, stdin) }
            guard bytes == length else { throw FrameError.invalid }
            do {
                emit(try analyzeJPEG(data, ms: DispatchTime.now().uptimeNanoseconds / 1_000_000))
                failures = 0
            } catch {
                failures += 1
                if failures >= 5 { throw error }
                emit("STATUS noface")
            }
        }
    }
}

// 只用旋转过的合成点和纯黑图像，不枚举或访问相机。
// Test tilted synthetic landmarks and a black frame without discovering or opening a camera.
private func selfTest() throws {
    func point(_ x: Double, _ y: Double) -> Point {
        Point(640 + x * 0.8 - y * 0.6, 360 + x * 0.6 + y * 0.8)
    }
    func ring(_ x: Double, _ y: Double, _ width: Double, _ height: Double) -> [Point] {
        [point(x - width / 2, y), point(x, y - height / 2),
         point(x + width / 2, y), point(x, y + height / 2)]
    }
    func close(_ a: Double, _ b: Double) -> Bool { abs(a - b) < 1e-6 }
    let right = Eye(lid: ring(-50, 0, 40, 8), brow: [point(-50, -16)], pupil: point(-46, 2))
    let left = Eye(lid: ring(50, 0, 40, 12), brow: [point(50, -20)], pupil: point(54, 2))
    let inner = ring(0, 72, 50, 20), outer = ring(0, 72, 80, 40)
    guard let e = Expression(right, left, inner, outer), let gaze = e.gaze,
          close(gaze.x, 0.10), close(gaze.y, 0.05), close(e.mouth, 0.25),
          close(e.eyeL, 0.30), close(e.eyeR, 0.20), close(e.browL, 0.50), close(e.browR, 0.40)
    else { throw FrameError.invalid }
    let line = e.line(ms: 42, confidence: 0.75, pitch: .pi / 6, yaw: -.pi / 4, roll: .pi / 2)
    let fields = line.split(separator: " ")
    guard fields.count == 13, fields[0] == "FACE", fields[1] == "42", fields[2] == "0.75",
          close(Double(fields[3]) ?? .nan, 30), close(Double(fields[4]) ?? .nan, -45),
          close(Double(fields[5]) ?? .nan, -90),
          close(Double(fields[10]) ?? .nan, 0.5 * cos(.pi / 4)),
          close(Double(fields[11]) ?? .nan, 0.4 * cos(.pi / 4)) else { throw FrameError.invalid }
    // 合成两眼间距因偏航缩短的投影，眉毛高度不变时结果应与正面相同。
    // Project a narrower eye baseline at constant brow height and recover the frontal measurements.
    for yaw in [-Double.pi / 6, Double.pi / 6] {
        let offset = 50 * cos(yaw)
        let a = Eye(lid: ring(offset, 0, 36, 12), brow: [point(offset, -20)], pupil: nil)
        let b = Eye(lid: ring(-offset, 0, 36, 8), brow: [point(-offset, -16)], pupil: nil)
        guard let turned = Expression(a, b, inner, outer) else { throw FrameError.invalid }
        let data = turned.line(ms: 0, confidence: 1, pitch: 0, yaw: yaw, roll: 0).split(separator: " ")
        guard close(Double(data[10]) ?? .nan, e.browL),
              close(Double(data[11]) ?? .nan, e.browR) else { throw FrameError.invalid }
    }

    // 眼睑中心随瞳孔下移，眼角未动，双眼宽度因转头而不同。
    // A downward glance moves the lids with the pupils. Perspective changes one eye width.
    let downL = Eye(lid: [point(32, 0), point(50, -2), point(68, 0), point(50, 8)],
                    brow: left.brow, pupil: point(50, 3))
    let downR = Eye(lid: [point(-69, 0), point(-50, -2), point(-31, 0), point(-50, 8)],
                    brow: right.brow, pupil: point(-50, 3))
    guard let down = Expression(downL, downR, inner, outer), let look = down.gaze,
          look.y > 0.07, close(down.browL, 0.5), close(down.browR, 0.4) else { throw FrameError.invalid }
    let blink = Eye(lid: ring(50, 0, 40, 0), brow: left.brow, pupil: left.pupil)
    let missing = Eye(lid: left.lid, brow: left.brow, pupil: nil)
    let outside = Eye(lid: left.lid, brow: left.brow, pupil: point(80, 0))
    guard let wink = Expression(blink, right, inner, outer), close(wink.eyeL, 0),
          wink.line(ms: 43, confidence: 1, pitch: 0, yaw: 0, roll: 0).contains(" - - "),
          let unseen = Expression(missing, right, inner, outer), unseen.gaze == nil,
          let bad = Expression(outside, right, inner, outer), bad.gaze == nil,
          Expression(left, left, inner, outer) == nil else { throw FrameError.invalid }

    var buffer: CVPixelBuffer?
    guard CVPixelBufferCreate(nil, 640, 360, kCVPixelFormatType_32BGRA, nil, &buffer) == kCVReturnSuccess,
          let image = buffer, CVPixelBufferLockBaseAddress(image, []) == kCVReturnSuccess else {
        throw FrameError.invalid
    }
    if let address = CVPixelBufferGetBaseAddress(image) {
        memset(address, 0, CVPixelBufferGetDataSize(image))
    }
    CVPixelBufferUnlockBaseAddress(image, [])
    guard try analyze(image, ms: 44) == "STATUS noface" else { throw FrameError.invalid }
    // 在内存中编码黑色 JPEG，验证手机输入也走同一套检测。
    // Encode a black JPEG in memory to exercise the same detector through the phone input.
    let jpeg = NSMutableData()
    guard let canvas = CGContext(data: nil, width: 640, height: 360, bitsPerComponent: 8, bytesPerRow: 0,
                                 space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue),
          let black = canvas.makeImage(),
          let destination = CGImageDestinationCreateWithData(jpeg, UTType.jpeg.identifier as CFString, 1, nil)
    else { throw FrameError.invalid }
    CGImageDestinationAddImage(destination, black, nil)
    guard CGImageDestinationFinalize(destination), try analyzeJPEG(jpeg as Data, ms: 45) == "STATUS noface",
          (try? analyzeJPEG(Data([0xff, 0xd8]), ms: 46)) == nil else { throw FrameError.invalid }
    // 指定合成框以实际运行特征点模型。空白图上的估算值没有语义，不能当作人脸样本。
    // Force landmark inference with a synthetic box. The estimates on a blank image are meaningless.
    let request = landmarkRequest()
    request.inputFaceObservations = [VNFaceObservation(
        requestRevision: VNDetectFaceRectanglesRequestRevision3,
        boundingBox: CGRect(x: 0.3, y: 0.1, width: 0.4, height: 0.8), roll: 0, yaw: 0, pitch: 0)]
    try VNImageRequestHandler(cvPixelBuffer: image, orientation: .up).perform([request])
}

switch Array(CommandLine.arguments.dropFirst()) {
case ["--probe"]:
    // 只发现设备，既不构造输入也不请求权限。 / Device discovery only. No input or permission request.
    emit(AVCaptureDevice.default(for: .video) == nil ? "STATUS missing" : "STATUS device")
case ["--capture"]:
    Capture().run()
case ["--jpeg"]:
    do {
        try jpegInput()
    } catch {
        emit("STATUS failed")
        exit(1)
    }
case ["--self-test"]:
    do {
        try selfTest()
        emit("STATUS ready")
    } catch {
        emit("STATUS failed")
        exit(1)
    }
default:
    emit("STATUS failed")
    exit(2)
}
