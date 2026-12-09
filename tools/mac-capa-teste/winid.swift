import CoreGraphics
let l = CGWindowListCopyWindowInfo([.optionOnScreenOnly], kCGNullWindowID) as! [[String: Any]]
for w in l where (w["kCGWindowOwnerName"] as? String) == "FramePlay" && (w["kCGWindowLayer"] as? Int) == 0 {
    let b = w["kCGWindowBounds"] as? [String: Any] ?? [:]
    if (b["Width"] as? Double ?? 0) > 200 { print(w["kCGWindowNumber"]!); break }
}
