import Foundation

/// The picker edits wall-clock fields in a synthetic Gregorian/UTC calendar.
/// UTC is only an internal coordinate system; an ISO suffix is never invented.
struct A2UIPickerDateModel {
    enum Mode {
        case date, time, dateTime

        init?(enableDate: Bool, enableTime: Bool) {
            switch (enableDate, enableTime) {
            case (true, true): self = .dateTime
            case (true, false): self = .date
            case (false, true): self = .time
            case (false, false): return nil
            }
        }
    }

    private struct Value {
        let date: String?
        let time: String?
        let day: Double
        let seconds: Double
        let offset: Int?

        func projected(_ mode: Mode) -> Value? {
            switch mode {
            case .date:
                guard let date = date else { return nil }
                return Value(date: date, time: nil, day: day, seconds: 0, offset: nil)
            case .time:
                guard let time = time else { return nil }
                return Value(date: nil, time: time, day: 0, seconds: seconds, offset: offset)
            case .dateTime:
                return date != nil && time != nil ? self : nil
            }
        }
    }

    let mode: Mode
    let calendar: Calendar
    let initialDate: Date
    let minimumDate: Date?
    let maximumDate: Date?
    private let original: Value?
    private let lower: Value?
    private let upper: Value?

    init?(mode: Mode, value: String, min: String = "", max: String = "",
          now: Date = Date(), localTimeZone: TimeZone = .current) {
        var calendar = Calendar(identifier: .gregorian)
        calendar.locale = Locale(identifier: "en_US_POSIX")
        calendar.timeZone = TimeZone(secondsFromGMT: 0)!
        self.calendar = calendar
        self.mode = mode

        let value = value.trimmingCharacters(in: .whitespacesAndNewlines)
        let min = min.trimmingCharacters(in: .whitespacesAndNewlines)
        let max = max.trimmingCharacters(in: .whitespacesAndNewlines)
        let original = Self.parse(value)?.projected(mode)
        guard value.isEmpty || original != nil else { return nil }
        self.original = original

        func bound(_ text: String) -> Value? {
            guard let parsed = Self.parse(text) else { return nil }
            if mode == .dateTime && parsed.time == nil { return parsed }
            return parsed.projected(mode)
        }
        let lower = bound(min)
        let upper = bound(max)
        guard min.isEmpty || lower != nil, max.isEmpty || upper != nil else { return nil }
        if let lower = lower, let upper = upper {
            let reversed = mode == .dateTime && upper.time == nil
                ? lower.day > upper.day : Self.compare(lower, upper) > 0
            if reversed { return nil }
        }
        self.lower = lower
        self.upper = upper

        var localCalendar = calendar
        localCalendar.timeZone = localTimeZone
        let nowFields = localCalendar.dateComponents([.year, .month, .day, .hour, .minute], from: now)
        guard let localNow = calendar.date(from: nowFields),
              let anchor = calendar.date(from: DateComponents(year: 2000, month: 1, day: 1)) else { return nil }
        func pickerDate(_ parsed: Value, isMaximum: Bool = false) -> Date? {
            let fields = (parsed.date ?? "2000-01-01").split(separator: "-").compactMap { Int($0) }
            let components = DateComponents(year: fields[0], month: fields[1], day: fields[2])
            guard let start = calendar.date(from: components) else { return nil }
            let check = calendar.dateComponents([.year, .month, .day], from: start)
            // UIKit's Gregorian calendar cannot represent the historical cutover gap.
            // Reject such dates instead of silently moving them by ten days.
            guard check.year == fields[0], check.month == fields[1], check.day == fields[2] else { return nil }
            // Wheels edit minutes only. Do not let Date's fractional rounding change
            // a valid 59.999... second value into the next editable minute.
            var seconds = parsed.time.map {
                Double(Int($0.prefix(2))! * 3600 + Int($0.dropFirst(3).prefix(2))! * 60)
            } ?? 0
            if mode == .dateTime && parsed.time == nil && isMaximum { seconds += 86340 }
            if let selectedOffset = original?.offset, let boundOffset = parsed.offset {
                seconds += Double(selectedOffset - boundOffset) * 60
            }
            return start.addingTimeInterval(seconds)
        }
        var minimumDate = lower.flatMap { pickerDate($0) }
        var maximumDate = upper.flatMap { pickerDate($0, isMaximum: true) }
        guard lower == nil || minimumDate != nil, upper == nil || maximumDate != nil else { return nil }
        if mode == .time {
            let end = anchor.addingTimeInterval(86399.999)
            minimumDate = Swift.max(minimumDate ?? anchor, anchor)
            maximumDate = Swift.min(maximumDate ?? end, end)
        }
        if let minimumDate = minimumDate, let maximumDate = maximumDate,
           minimumDate > maximumDate { return nil }
        self.minimumDate = minimumDate
        self.maximumDate = maximumDate

        var initialDate: Date
        if let original = original {
            guard let date = pickerDate(original) else { return nil }
            initialDate = date
        } else if mode == .time {
            initialDate = anchor.addingTimeInterval(Double((nowFields.hour ?? 0) * 3600 + (nowFields.minute ?? 0) * 60))
        } else {
            initialDate = localNow
        }
        if let minimumDate = minimumDate { initialDate = Swift.max(initialDate, minimumDate) }
        if let maximumDate = maximumDate { initialDate = Swift.min(initialDate, maximumDate) }
        self.initialDate = initialDate
    }

    /// Only date/hour/minute are editable. Keep seconds, fraction and suffix verbatim,
    /// including their absence. No edit (or returning to the original fields) is lossless.
    func result(for selected: Date) -> String? {
        let fields = calendar.dateComponents([.year, .month, .day, .hour, .minute], from: selected)
        guard let year = fields.year, (1...9999).contains(year),
              let month = fields.month, let day = fields.day,
              let hour = fields.hour, let minute = fields.minute else { return nil }
        let date = String(format: "%04d-%02d-%02d", year, month, day)
        let prefix = String(format: "%02d:%02d", hour, minute)
        let time = prefix + (original?.time.map { String($0.dropFirst(5)) } ?? ":00")
        let text: String
        switch mode {
        case .date: text = date
        case .time: text = time
        case .dateTime: text = date + "T" + time
        }
        guard let parsed = Self.parse(text) else { return nil }
        if let lower = lower, Self.compare(parsed, lower) < 0 { return nil }
        if let upper = upper {
            if mode == .dateTime && upper.time == nil {
                if parsed.day > upper.day { return nil }
            } else if Self.compare(parsed, upper) > 0 { return nil }
        }
        return text
    }

    private static func compare(_ left: Value, _ right: Value) -> Int {
        let useOffset = left.offset != nil && right.offset != nil
        func number(_ value: Value) -> Double {
            value.day * 86400 + value.seconds -
                (useOffset ? Double(value.offset ?? 0) * 60 : 0)
        }
        let a = number(left), b = number(right)
        return a == b ? 0 : (a < b ? -1 : 1)
    }

    private static func parse(_ text: String) -> Value? {
        guard !text.isEmpty else { return nil }
        let parts = text.components(separatedBy: "T")
        let date: String?
        let time: String?
        if parts.count == 2 {
            date = parts[0]; time = parts[1]
        } else if parts.count == 1 && text.range(of: "^[0-9]{4}-[0-9]{2}-[0-9]{2}$", options: .regularExpression) != nil {
            date = text; time = nil
        } else if parts.count == 1 {
            date = nil; time = text
        } else { return nil }
        var day = 0.0
        if let date = date {
            guard date.range(of: "^[0-9]{4}-[0-9]{2}-[0-9]{2}$", options: .regularExpression) != nil else { return nil }
            let fields = date.split(separator: "-").compactMap { Int($0) }
            guard fields.count == 3 else { return nil }
            let year = fields[0], month = fields[1], dateDay = fields[2]
            guard (1...9999).contains(year), (1...12).contains(month) else { return nil }
            let leap = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)
            let monthDays = [31, leap ? 29 : 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31]
            guard (1...monthDays[month - 1]).contains(dateDay) else { return nil }
            let previous = year - 1
            day = Double(previous * 365 + previous / 4 - previous / 100 + previous / 400 +
                         monthDays.prefix(month - 1).reduce(0, +) + dateDay - 1)
        }
        var seconds = 0.0
        var offset: Int?
        if let time = time {
            let pattern = "^([0-9]{2}):([0-9]{2})(?::([0-9]{2})(\\.[0-9]+)?)?(Z|[+-][0-9]{2}:[0-9]{2})?$"
            guard let regex = try? NSRegularExpression(pattern: pattern),
                  let match = regex.firstMatch(in: time, range: NSRange(time.startIndex..., in: time)),
                  match.range.length == time.utf16.count else { return nil }
            func group(_ index: Int) -> String {
                guard let range = Range(match.range(at: index), in: time) else { return "" }
                return String(time[range])
            }
            let hour = Int(group(1))!, minute = Int(group(2))!, second = Int(group(3)) ?? 0
            guard hour < 24, minute < 60, second < 60 else { return nil }
            seconds = Double(hour * 3600 + minute * 60 + second) + (Double(group(4)) ?? 0)
            let zone = group(5)
            if zone == "Z" { offset = 0 }
            else if !zone.isEmpty {
                let zoneFields = zone.dropFirst().split(separator: ":").compactMap { Int($0) }
                guard zoneFields.count == 2, zoneFields[0] < 24, zoneFields[1] < 60 else { return nil }
                offset = (zoneFields[0] * 60 + zoneFields[1]) * (zone.hasPrefix("-") ? -1 : 1)
            }
        }
        return Value(date: date, time: time, day: day, seconds: seconds, offset: offset)
    }
}
