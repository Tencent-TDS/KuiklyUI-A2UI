import Foundation

private var assertionCount = 0

private func expectEqual<T: Equatable>(_ actual: T, _ expected: T, _ message: String = "",
                                      file: StaticString = #file, line: UInt = #line) {
    assertionCount += 1
    if actual != expected {
        fatalError("\(message): expected \(expected), got \(actual)", file: file, line: line)
    }
}

private func expectNil<T>(_ actual: T?, _ message: String = "",
                          file: StaticString = #file, line: UInt = #line) {
    assertionCount += 1
    if let actual = actual { fatalError("\(message): expected nil, got \(actual)", file: file, line: line) }
}

final class A2UIPickerDateModelTests {
    private func selected(_ model: A2UIPickerDateModel, year: Int = 2025, month: Int = 3,
                          day: Int = 9, hour: Int = 10, minute: Int = 20) -> Date {
        model.calendar.date(from: DateComponents(year: year, month: month, day: day,
                                                 hour: hour, minute: minute))!
    }

    func testUnchangedValuesAreLosslessAcrossModes() {
        let cases: [(A2UIPickerDateModel.Mode, String)] = [
            (.date, "2024-02-29"), (.date, "0001-01-01"), (.date, "1582-10-04"),
            (.date, "1582-10-15"),
            (.date, "9999-12-31"), (.time, "10:20"), (.time, "10:20Z"),
            (.time, "10:20:37.123456789+08:00"), (.time, "10:20:59.000-05:30"),
            (.time, "10:20:37.50"), (.time, "10:20:37-00:00"),
            (.time, "10:20:37+23:59"), (.time, "23:59:59.99999999999999999999+08:00"),
            (.dateTime, "2025-03-09T10:20"),
            (.dateTime, "2025-12-31T23:59:59.99999999999999999999Z"),
            (.dateTime, "9999-12-31T23:59:59.99999999999999999999"),
            (.dateTime, "2025-03-09T10:20:37.123456789Z"),
            (.dateTime, "2025-03-09T10:20:37.50+08:00"),
            (.dateTime, "2025-03-09T10:20:37.50-05:30"),
            (.dateTime, "2025-03-09T10:20:37.50")
        ]
        for (mode, value) in cases {
            guard let model = A2UIPickerDateModel(mode: mode, value: value) else {
                fatalError("Rejected valid input: \(value)")
            }
            expectEqual(model.result(for: model.initialDate), value, value)
            let minuteFields = model.calendar.dateComponents([.year, .month, .day, .hour, .minute], from: model.initialDate)
            let zeroSeconds = model.calendar.date(from: minuteFields)!
            expectEqual(model.result(for: zeroSeconds), value, value)
        }
    }

    func testEditsKeepSecondsFractionAndSuffix() {
        let dateTime = A2UIPickerDateModel(mode: .dateTime, value: "2025-03-09T10:20:37.123456789-05:30")!
        expectEqual(dateTime.result(for: selected(dateTime, day: 10)), "2025-03-10T10:20:37.123456789-05:30")
        expectEqual(dateTime.result(for: selected(dateTime, hour: 11, minute: 21)), "2025-03-09T11:21:37.123456789-05:30")
        let time = A2UIPickerDateModel(mode: .time, value: "10:20:37.50")!
        expectEqual(time.result(for: selected(time, year: 2000, month: 1, day: 1, hour: 12)), "12:20:37.50")
        let minuteOnly = A2UIPickerDateModel(mode: .time, value: "10:20+08:00")!
        expectEqual(minuteOnly.result(for: selected(minuteOnly, hour: 12)), "12:20+08:00")
    }

    func testLocalSelectionsNeverInventUTCAndReopenWithoutShifting() {
        let cases: [(A2UIPickerDateModel.Mode, String, String)] = [
            (.time, "09:00:00", "14:35:00"),
            (.time, "09:00", "14:35"),
            (.dateTime, "2026-01-15T14:30:00", "2026-01-16T14:35:00"),
            (.dateTime, "2026-01-15T14:30:37.50", "2026-01-16T14:35:37.50")
        ]
        for secondsFromGMT in [8 * 3600, -8 * 3600] {
            let zone = TimeZone(secondsFromGMT: secondsFromGMT)!
            for (mode, value, expected) in cases {
                let model = A2UIPickerDateModel(mode: mode, value: value, localTimeZone: zone)!
                expectEqual(model.result(for: model.initialDate), value)
                let result = model.result(for: selected(model, year: 2026, month: 1, day: 16, hour: 14, minute: 35))
                expectEqual(result, expected)
                let reopened = A2UIPickerDateModel(mode: mode, value: result!, localTimeZone: zone)!
                expectEqual(reopened.calendar.component(.hour, from: reopened.initialDate), 14)
                expectEqual(reopened.calendar.component(.minute, from: reopened.initialDate), 35)
                expectEqual(reopened.result(for: reopened.initialDate), expected)
            }
        }
    }

    func testEmptySelectionUsesLocalDateAcrossMidnight() {
        let now = ISO8601DateFormatter().date(from: "2026-12-22T20:15:37Z")!
        let cases = [(8 * 3600, "2026-12-23", "04:15:00"), (-8 * 3600, "2026-12-22", "12:15:00")]
        for (secondsFromGMT, date, time) in cases {
            let zone = TimeZone(secondsFromGMT: secondsFromGMT)!
            for mode: A2UIPickerDateModel.Mode in [.date, .time, .dateTime] {
                let model = A2UIPickerDateModel(mode: mode, value: "", now: now, localTimeZone: zone)!
                let expected = mode == .date ? date : (mode == .time ? time : date + "T" + time)
                expectEqual(model.result(for: model.initialDate), expected)
            }
        }
    }

    func testModeProjectionAndEmptyDefaults() {
        let raw = "2025-03-09T10:20:37.50+08:00"
        let date = A2UIPickerDateModel(mode: .date, value: raw)!
        let time = A2UIPickerDateModel(mode: .time, value: raw)!
        expectEqual(date.result(for: date.initialDate), "2025-03-09")
        expectEqual(time.result(for: time.initialDate), "10:20:37.50+08:00")
        let now = ISO8601DateFormatter().date(from: "2025-03-09T02:20:37Z")!
        let zone = TimeZone(secondsFromGMT: 8 * 3600)!
        for mode: A2UIPickerDateModel.Mode in [.date, .time, .dateTime] {
            let model = A2UIPickerDateModel(mode: mode, value: "", now: now, localTimeZone: zone)!
            let expected = mode == .date ? "2025-03-09" : (mode == .time ? "10:20:00" : "2025-03-09T10:20:00")
            expectEqual(model.result(for: model.initialDate), expected)
        }
        expectNil(A2UIPickerDateModel.Mode(enableDate: false, enableTime: false))
    }

    func testDateAndTimeOnlyBounds() {
        let date = A2UIPickerDateModel(mode: .date, value: "2025-03-09", min: "2025-03-08", max: "2025-03-10")!
        expectEqual(date.result(for: selected(date, day: 10, hour: 23, minute: 59)), "2025-03-10")
        expectNil(date.result(for: selected(date, day: 11)))
        expectNil(date.result(for: selected(date, day: 7)))
        let time = A2UIPickerDateModel(mode: .time, value: "10:20:37.50+08:00", min: "09:00:00+08:00", max: "11:00:00+08:00")!
        expectEqual(time.result(for: time.initialDate), "10:20:37.50+08:00")
        expectNil(time.result(for: selected(time, hour: 8)))
        expectNil(time.result(for: selected(time, hour: 11, minute: 0)))
        expectEqual(time.calendar.component(.year, from: time.minimumDate!), 2000)
        expectEqual(time.calendar.component(.day, from: time.maximumDate!), 1)
    }

    func testOffsetsCompareAsInstantsOnlyWhenBothHaveOffsets() {
        let model = A2UIPickerDateModel(mode: .dateTime, value: "2025-03-09T10:20:37+08:00", min: "2025-03-09T02:00:00Z", max: "2025-03-09T03:00:00Z")!
        expectEqual(model.result(for: model.initialDate), "2025-03-09T10:20:37+08:00")
        expectEqual(model.calendar.component(.hour, from: model.minimumDate!), 10)
        expectEqual(model.calendar.component(.hour, from: model.maximumDate!), 11)
        expectNil(model.result(for: selected(model, hour: 9)))
        let floating = A2UIPickerDateModel(mode: .time, value: "10:20:37", min: "09:00Z", max: "11:00Z")!
        expectEqual(floating.result(for: floating.initialDate), "10:20:37")
        let crossing = A2UIPickerDateModel(mode: .time, value: "18:00:37+08:00", min: "09:00Z", max: "17:00Z")!
        expectNil(crossing.result(for: selected(crossing, hour: 1, minute: 0)))
        expectEqual(crossing.calendar.component(.hour, from: crossing.minimumDate!), 17)
        expectEqual(crossing.calendar.component(.hour, from: crossing.maximumDate!), 23)
        expectNil(A2UIPickerDateModel(mode: .time, value: "10:20-12:00", min: "09:00Z", max: "10:00Z"))
    }

    func testDateOnlyDateTimeMaximumIncludesEntireDay() {
        let model = A2UIPickerDateModel(mode: .dateTime, value: "2025-03-09T23:59:59.999999+08:00", min: "2025-03-09T12:00:00", max: "2025-03-09")!
        expectEqual(model.result(for: model.initialDate), "2025-03-09T23:59:59.999999+08:00")
        expectNil(model.result(for: selected(model, day: 10)))
        expectNil(model.result(for: selected(model, hour: 11)))
    }

    func testInvalidAndReversedBoundsRejectSafely() {
        for invalid in ["garbage", "2025-02-29", "2025-13-01", "0000-01-01", "2025-03-09T24:00", "2025-03-09T10:60", "2025-03-09T10:20:60", "2025-03-09T10:20+24:00", "2025-03-09T10:20+08:60", "2025-03-09T10:20.5"] {
            expectNil(A2UIPickerDateModel(mode: .dateTime, value: invalid), invalid)
            expectNil(A2UIPickerDateModel(mode: .dateTime, value: "", min: invalid), invalid)
            expectNil(A2UIPickerDateModel(mode: .dateTime, value: "", max: invalid), invalid)
        }
        expectNil(A2UIPickerDateModel(mode: .date, value: "2025-03-09", min: "2025-03-10", max: "2025-03-08"))
        expectNil(A2UIPickerDateModel(mode: .time, value: "10:20", min: "11:00", max: "09:00"))
        expectNil(A2UIPickerDateModel(mode: .dateTime, value: "2025-03-09T10:20", min: "2025-03-10", max: "2025-03-09"))
        expectNil(A2UIPickerDateModel(mode: .dateTime, value: "2025-03-09T10:20", min: "2025-03-09T10:00Z", max: "2025-03-09T11:00+08:00"))
        expectNil(A2UIPickerDateModel(mode: .time, value: "10:20", min: "2025-03-09"))
        expectNil(A2UIPickerDateModel(mode: .date, value: "1582-10-10"))
        expectNil(A2UIPickerDateModel(mode: .date, value: "2025-03-09", min: "1582-10-10"))
    }

    func testOutOfRangeInitialValueIsClampedWithoutInvalidWriteback() {
        let model = A2UIPickerDateModel(mode: .time, value: "08:00:37.50Z", min: "09:00Z", max: "11:00Z")!
        expectEqual(model.result(for: model.initialDate), "09:00:37.50Z")
        let noValidMinute = A2UIPickerDateModel(mode: .time, value: "09:00:37Z", min: "09:00:00Z", max: "09:00:10Z")!
        expectNil(noValidMinute.result(for: noValidMinute.initialDate))
    }

    static let allTests = [
        ("testUnchangedValuesAreLosslessAcrossModes", testUnchangedValuesAreLosslessAcrossModes),
        ("testEditsKeepSecondsFractionAndSuffix", testEditsKeepSecondsFractionAndSuffix),
        ("testLocalSelectionsNeverInventUTCAndReopenWithoutShifting", testLocalSelectionsNeverInventUTCAndReopenWithoutShifting),
        ("testEmptySelectionUsesLocalDateAcrossMidnight", testEmptySelectionUsesLocalDateAcrossMidnight),
        ("testModeProjectionAndEmptyDefaults", testModeProjectionAndEmptyDefaults),
        ("testDateAndTimeOnlyBounds", testDateAndTimeOnlyBounds),
        ("testOffsetsCompareAsInstantsOnlyWhenBothHaveOffsets", testOffsetsCompareAsInstantsOnlyWhenBothHaveOffsets),
        ("testDateOnlyDateTimeMaximumIncludesEntireDay", testDateOnlyDateTimeMaximumIncludesEntireDay),
        ("testInvalidAndReversedBoundsRejectSafely", testInvalidAndReversedBoundsRejectSafely),
        ("testOutOfRangeInitialValueIsClampedWithoutInvalidWriteback", testOutOfRangeInitialValueIsClampedWithoutInvalidWriteback)
    ]
}

@main
struct A2UIPickerDateModelTestRunner {
    static func main() {
        let tests = A2UIPickerDateModelTests()
        for (name, test) in A2UIPickerDateModelTests.allTests {
            test(tests)()
            print("PASS \(name)")
        }
        print("Passed \(A2UIPickerDateModelTests.allTests.count) test groups, \(assertionCount) assertions")
    }
}
