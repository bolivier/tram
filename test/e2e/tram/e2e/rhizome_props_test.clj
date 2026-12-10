(ns tram.e2e.rhizome-props-test
  (:require [clojure.test :refer [deftest is use-fixtures]]
            [tram.e2e.harness :as e2e]))

(use-fixtures :each e2e/with-fresh-state)

(deftest disable-button-with-props-test
  (e2e/with-page [page]
    (e2e/visit! page :route/props-test-page)
    (let [button (e2e/get-by-role page :button {:name "Save"})]
      (is (e2e/present? button))
      (is (= nil (e2e/attribute button "disabled")))
      (.click button)
      (is (= "true" (e2e/attribute button "disabled")))
      (is (eventually (= nil (e2e/attribute button "disabled")))))))
