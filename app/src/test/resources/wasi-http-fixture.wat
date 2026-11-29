(component
  (import "wasi:http/types@0.2.10" (instance (export "fields" (type (sub resource)))))
  (import "wasi:http/outgoing-handler@0.2.10" (instance))
  (type $info (record (field "name" string) (field "hosts" (list string))))
  (export $exported-info "provider-info" (type $info))
  (core module $m
    (memory (export "memory") 1)
    (data (i32.const 0) "\10\00\00\00\07\00\00\00\00\00\00\00\00\00\00\00fixture")
    (func (export "info") (result i32) i32.const 0))
  (core instance $i (instantiate $m))
  (func (export "info") (result $exported-info) (canon lift (core func $i "info") (memory (core memory $i "memory"))))
)
