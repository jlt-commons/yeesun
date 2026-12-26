(ns antq.util.maven-last-modified-test
  (:require
   [antq.test-helper :as h]
   [antq.test-report]
   [antq.util.maven :as sut]
   [clojure.test :as t]
   [matcher-combinators.matchers :as m]
   [matcher-combinators.test])
  (:import
   java.time.Instant))

(t/deftest last-modified-test
  (h/with-server {"/ok"         {:response-headers {"Last-Modified" "Tue, 20 Oct 2026 08:20:13 GMT"}}
                  "/no-header"  {}
                  "/bad-header" {:response-headers {"Last-Modified" "yesterday"}}
                  "/missing"    {:response-status 404
                                 :response-headers {"Last-Modified" "Tue, 20 Oct 2026 08:20:13 GMT"}}}
    (fn [{:keys [base-url requests-atom]}]
      (t/is (= (Instant/parse "2026-10-20T08:20:13Z")
               (sut/last-modified (str base-url "/ok"))))
      (t/is (match? (m/nested-equals
                     [{:path "/ok"
                       :method :head
                       :auth nil
                       :user-agent #"yeesun/\d.* jolt/\d.*"}])
                    @requests-atom))

      (t/testing "no usable date"
        (t/is (nil? (sut/last-modified (str base-url "/no-header"))))
        (t/is (nil? (sut/last-modified (str base-url "/bad-header"))))
        (t/is (nil? (sut/last-modified (str base-url "/missing")))))))

  (t/testing "unreachable or unsupported repository"
    (t/is (nil? (sut/last-modified "http://127.0.0.1:1/ok")))
    (t/is (nil? (sut/last-modified "s3://bucket/ok")))))
