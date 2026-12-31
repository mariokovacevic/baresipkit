#if canImport(UIKit)
    import AVKit
    import Combine
    import os
    import UIKit
    import BaresipKit

    @MainActor
    public final class BaresipPictureInPicture: ObservableObject {
        private static let logger = Logger(subsystem: "BaresipKitVideo", category: "pip")
        private static let defaultSize = CGSize(width: 640, height: 480)

        public static var isSupported: Bool {
            AVPictureInPictureController.isPictureInPictureSupported()
        }

        @Published public private(set) var isActive = false
        @Published public private(set) var isPossible = false

        public var startsAutomatically: Bool {
            didSet { controller?.canStartPictureInPictureAutomaticallyFromInline = startsAutomatically }
        }

        public var onRestore: (@MainActor () -> Void)?

        private weak var view: BaresipVideoView?
        private var shownView: BaresipVideoView?
        private var controller: AVPictureInPictureController?
        private var content: AVPictureInPictureVideoCallViewController?
        private var video: BaresipVideoView?
        private var possibleObservation: NSKeyValueObservation?
        private var startedInApp = false
        private let events = PictureInPictureEvents()

        public init(startsAutomatically: Bool = true) {
            self.startsAutomatically = startsAutomatically
            events.owner = self
        }

        public func attach(to view: BaresipVideoView) {
            guard self.view !== view else { return }
            stopForwarding()
            self.view?.onWindowChange = nil
            self.view = view
            view.onWindowChange = { [weak self, weak view] in
                guard let self, let view, self.view === view else { return }
                windowChanged(of: view)
            }
            if isActive {
                forwardFrames(of: view)
                if UIApplication.shared.applicationState == .active {
                    stop()
                }
            } else {
                tearDown()
                windowChanged(of: view)
            }
        }

        public func detach() {
            controller?.stopPictureInPicture()
            finish()
            tearDown()
            view?.onWindowChange = nil
            view = nil
        }

        public func start() {
            guard let controller, !controller.isPictureInPictureActive else { return }
            controller.startPictureInPicture()
        }

        public func stop() {
            controller?.stopPictureInPicture()
        }

        private func windowChanged(of view: BaresipVideoView) {
            guard !isActive else { return }
            if view.window == nil {
                tearDown()
            } else if controller == nil, Self.isSupported {
                setUp(for: view)
            }
        }

        private func setUp(for view: BaresipVideoView) {
            let content = AVPictureInPictureVideoCallViewController()
            content.preferredContentSize = Self.defaultSize
            let video = BaresipVideoView(frame: content.view.bounds)
            video.autoresizingMask = [.flexibleWidth, .flexibleHeight]
            content.view.addSubview(video)
            self.content = content
            self.video = video
            forwardFrames(of: view)

            let source = AVPictureInPictureController.ContentSource(
                activeVideoCallSourceView: view,
                contentViewController: content
            )
            let controller = AVPictureInPictureController(contentSource: source)
            controller.canStartPictureInPictureAutomaticallyFromInline = startsAutomatically
            controller.delegate = events
            self.controller = controller
            possibleObservation = controller.observe(
                \.isPictureInPicturePossible,
                options: [.initial, .new]
            ) { [weak self] _, change in
                let possible = change.newValue ?? false
                Task { @MainActor in self?.updatePossible(possible) }
            }
        }

        private func forwardFrames(of view: BaresipVideoView) {
            guard let video else { return }
            let renderer = video.renderer
            let lastSize = OSAllocatedUnfairLock(initialState: CGSize.zero)
            let show: @Sendable (BaresipVideoFrame) -> Void = { [weak self] frame in
                renderer.render(frame)
                let size = CGSize(width: frame.width, height: frame.height)
                let changed = lastSize.withLock { last in
                    defer { last = size }
                    return last != size
                }
                guard changed else { return }
                Task { @MainActor in self?.updateContentSize(size) }
            }
            view.forwarded.setHandlers(onFrame: show, onSize: nil)
            if let frame = view.currentFrame {
                show(frame)
            }
        }

        private func stopForwarding() {
            view?.forwarded.setHandlers(onFrame: nil, onSize: nil)
        }

        private func tearDown() {
            possibleObservation?.invalidate()
            possibleObservation = nil
            stopForwarding()
            controller?.delegate = nil
            controller = nil
            content = nil
            video = nil
            isPossible = false
        }

        fileprivate func willStart() {
            startedInApp = UIApplication.shared.applicationState == .active
        }

        fileprivate func failedToStart(_ reason: String) {
            startedInApp = false
            Self.logger.error("picture in picture did not start: \(reason, privacy: .public)")
        }

        fileprivate func began() {
            shownView = view
            view?.isInPictureInPicture = true
            isActive = true
        }

        private func finish() {
            isActive = false
            startedInApp = false
            let shown = shownView
            shownView = nil
            shown?.isInPictureInPicture = false
            shown?.detachAfterPictureInPicture?()
            shown?.detachAfterPictureInPicture = nil
        }

        fileprivate func ended() {
            let replaced = shownView !== view
            finish()
            guard let view else {
                tearDown()
                return
            }
            if replaced {
                tearDown()
            }
            windowChanged(of: view)
        }

        private func updatePossible(_ possible: Bool) {
            isPossible = possible && controller != nil
        }

        private func updateContentSize(_ size: CGSize) {
            guard size.width > 0, size.height > 0 else { return }
            content?.preferredContentSize = size
        }

        fileprivate func applicationBecameActive() {
            if isActive, !startedInApp {
                stop()
            }
        }
    }

    @MainActor
    private final class PictureInPictureEvents: NSObject, AVPictureInPictureControllerDelegate {
        weak var owner: BaresipPictureInPicture?

        override init() {
            super.init()
            NotificationCenter.default.addObserver(
                self,
                selector: #selector(applicationBecameActive),
                name: UIApplication.didBecomeActiveNotification,
                object: nil
            )
        }

        @objc private func applicationBecameActive() {
            owner?.applicationBecameActive()
        }

        nonisolated func pictureInPictureControllerWillStartPictureInPicture(
            _ pictureInPictureController: AVPictureInPictureController
        ) {
            MainActor.assumeIsolated { owner?.willStart() }
        }

        nonisolated func pictureInPictureControllerDidStartPictureInPicture(
            _ pictureInPictureController: AVPictureInPictureController
        ) {
            MainActor.assumeIsolated { owner?.began() }
        }

        nonisolated func pictureInPictureControllerDidStopPictureInPicture(
            _ pictureInPictureController: AVPictureInPictureController
        ) {
            MainActor.assumeIsolated { owner?.ended() }
        }

        nonisolated func pictureInPictureController(
            _ pictureInPictureController: AVPictureInPictureController,
            failedToStartPictureInPictureWithError error: Error
        ) {
            let reason = "\(error)"
            MainActor.assumeIsolated { owner?.failedToStart(reason) }
        }

        nonisolated func pictureInPictureController(
            _ pictureInPictureController: AVPictureInPictureController,
            restoreUserInterfaceForPictureInPictureStopWithCompletionHandler completionHandler: @escaping (Bool) -> Void
        ) {
            MainActor.assumeIsolated { owner?.onRestore?() }
            completionHandler(true)
        }
    }
#endif
