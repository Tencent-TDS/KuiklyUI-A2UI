Pod::Spec.new do |spec|
  spec.name             = "KuiklyA2UIIOSRender"
  spec.version          = ENV['A2UI_VERSION'] || '1.0.0'
  spec.summary          = "A2UI iOS Render Module"
  spec.description      = <<-DESC
                        A2UI iOS platform render implementation.
                        Bridges A2UI message stream to Kuikly's native render pipeline
                        using KuiklyRenderLayerHandler with proper threading model.
                        DESC
  spec.homepage         = "https://github.com/Tencent-TDS/KuiklyUI-A2UI"
  spec.license          = { :type => "Apache-2.0", :file => "LICENSE" }
  spec.preserve_paths   = ['LICENSE', 'THIRD_PARTY_LICENSES', 'licenses/**/*']
  spec.author           = "Kuikly Team"
  spec.ios.deployment_target = '15.0'
  spec.source           = { :git => "https://github.com/Tencent-TDS/KuiklyUI-A2UI.git", :tag => "#{spec.version}" }
  spec.user_target_xcconfig = { 'CLANG_ALLOW_NON_MODULAR_INCLUDES_IN_FRAMEWORK_MODULES' => 'YES' }
  spec.requires_arc     = true

  spec.source_files     = 'a2ui-render-ios/Sources/**/*.{h,m,mm,swift}'
  spec.public_header_files = 'a2ui-render-ios/Sources/**/*.h'

  _kuikly_version = (ENV['KUIKLY_VERSION'] || '2.30.0-beta').sub(/-SNAPSHOT\z/, '')
  spec.dependency 'KuiklyIOSRender', _kuikly_version

  spec.pod_target_xcconfig = {
    'OTHER_LDFLAGS' => '-ObjC'
  }

  spec.ios.frameworks = [
    'UIKit',
    'QuartzCore',
    'CoreGraphics',
    'Foundation'
  ]
  spec.swift_versions = ['5.0']
end
